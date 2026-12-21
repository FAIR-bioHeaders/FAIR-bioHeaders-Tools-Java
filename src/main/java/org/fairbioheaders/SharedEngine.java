/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import io.github.fairbioheaders.core.FhCore;
import io.github.fairbioheaders.core.FhEngine;
import io.github.fairbioheaders.core.FhException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Opt-in adapter for the FASTA verification slice on the shared Rust engine through its
 * WebAssembly JVM host (Chicory). This class does not implement header rules: it passes the
 * exact decompressed input bytes to {@link FhEngine#verify(byte[], int, int)} and maps the
 * returned report into the historical {@link VerifyResult}/{@link Issue} API.
 *
 * <p>The slice is deliberately narrow: FASTA only, no parent-link operation, and no forwarded
 * draft-lane selection. Every rejection outside that slice is a structured error, never a silent
 * fallback to the historical reader. The default path in {@link BioHeaders} remains unchanged.
 */
final class SharedEngine {

    /** The exact artifact whose jar and embedded module are pinned by the acceptance tests. */
    static final String ARTIFACT = "io.github.fair-bioheaders:fair-bioheaders-core-wasm:0.10.0";
    static final String JAR_SHA256 =
        "5453df3d4af102dae7aa4e20da3f8820597bd6d6e7fa6f0869be816c7de99c48";
    static final String MODULE_SHA256 =
        "7af74084bbeee5947362b21ad72a52b15dd5f3a5776527ebaf596b8473931b45";
    static final String ENGINE_VERSION = "0.10.0";
    static final String ABI_VERSION = "0.7";
    static final String WASM_INTERFACE = "0.10";
    static final String BUNDLE_ID = "fhb-e4069b5663d5922e";
    static final String BUNDLE_MANIFEST_SHA256 =
        "e4069b5663d5922eb8e4cbe76bff09300fd4cd9a8390776ff36e61d49d14724b";
    static final String SPEC_COMMIT = "72cb46b98160ecc7a7f20ef579a6879d5030c40b";
    static final String PROFILE_ID = "python";
    static final String PROFILE_SHA256 =
        "19ccc185793fec3b76917253d1d8ab8f250976866c1562d0384ba20df1e9b260";

    private static final ObjectMapper JSON = new ObjectMapper();

    private SharedEngine() {
    }

    /**
     * Verify FASTA bytes through the shared engine. Returns {@code null} when this slice does not
     * handle the request, otherwise a structured result or rejection; no exception is thrown for
     * an unsupported scope or an engine call failure.
     */
    static VerifyResult verify(byte[] data, Kind kind, ParentLinks.ParentSource parents,
                               Options options) {
        VerifyResult rejection = preflight(kind, parents, options);
        if (rejection != null) {
            return rejection;
        }
        Objects.requireNonNull(data, "data");
        try (FhEngine engine = FhCore.load().engine()) {
            String report = engine.verify(data, FhCore.OP_VERIFY, FhCore.C_FASTA);
            return mapReport(report);
        } catch (FhException e) {
            return failure(e);
        } catch (RuntimeException e) {
            return invalid("engine", "shared-engine call failed: "
                + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /** Structured rejection for an unsupported slice combination, or null when in scope. */
    static VerifyResult preflight(Kind kind, ParentLinks.ParentSource parents, Options options) {
        if (kind != Kind.FASTA) {
            return invalid("engine", "shared-engine FASTA slice does not handle " + kind
                + "; use the default historical reader for this container");
        }
        if (parents != null) {
            return invalid("engine",
                "shared-engine FASTA slice does not support parent-link checks; use the default"
                    + " historical reader for --parent/derivedFrom verification");
        }
        if (options.draftContractsEnabled()) {
            return invalid("engine",
                "shared-engine FASTA slice does not forward draft-lane options; disable the draft"
                    + " lane or use the default historical reader");
        }
        return null;
    }

    /** Map one engine report JSON document into the public result shape. */
    static VerifyResult mapReport(String reportJson) {
        JsonNode report;
        try {
            report = JSON.readTree(reportJson);
        } catch (RuntimeException e) {
            return invalid("engine", "shared-engine returned an unreadable report: "
                + e.getMessage());
        }
        if (report == null || !report.isObject()) {
            return invalid("engine", "shared-engine returned a non-object report");
        }

        List<Issue> issues = new ArrayList<>();
        JsonNode diagnostics = report.get("diagnostics");
        if (diagnostics != null && diagnostics.isArray()) {
            for (JsonNode diagnostic : diagnostics) {
                String severityText = text(diagnostic, "severity");
                Severity severity = "warning".equalsIgnoreCase(severityText)
                    ? Severity.WARNING : Severity.ERROR;
                String code = text(diagnostic, "code");
                String rule = text(diagnostic, "rule");
                if (rule == null || rule.isBlank()) {
                    rule = code == null || code.isBlank() ? "engine" : code;
                }
                String message = text(diagnostic, "message");
                if (message == null || message.isBlank()) {
                    message = code == null || code.isBlank() ? "shared-engine diagnostic" : code;
                }
                issues.add(new Issue(severity, rule, message));
            }
        }

        String outcome = text(report, "outcome");
        VerifyResult.Status status;
        if ("valid".equals(outcome)) {
            status = VerifyResult.Status.VALID;
        } else if ("unsupported".equals(outcome)) {
            status = VerifyResult.Status.UNSUPPORTED_VERSION;
        } else if ("invalid".equals(outcome)) {
            status = VerifyResult.Status.INVALID;
        } else {
            status = VerifyResult.Status.INVALID;
            issues.add(Issue.error("engine",
                "shared-engine report has an unknown outcome: " + outcome));
        }
        if (status != VerifyResult.Status.VALID
                && issues.stream().noneMatch(i -> i.severity() == Severity.ERROR)) {
            issues.add(Issue.error("engine", "shared-engine reported " + status
                + " without an error diagnostic"));
        }

        JsonNode checksum = report.get("checksum");
        String stated = checksum != null && checksum.isObject()
            ? text(checksum, "stated") : null;
        String computed = checksum != null && checksum.isObject()
            ? text(checksum, "computed") : null;
        JsonNode metadata = report.get("metadata");
        if (metadata != null && metadata.isNull()) {
            metadata = null;
        }
        return new VerifyResult(status, stated, computed, metadata, issues);
    }

    /** Map an engine call failure into a structured issue, never a raw runtime exception. */
    static VerifyResult failure(FhException e) {
        String reason = e.reason() == null ? "" : ", reason=" + e.reason();
        return invalid("engine", "shared-engine call failed (" + e.error() + ", code "
            + e.code() + reason + "): " + e.getMessage());
    }

    private static VerifyResult invalid(String rule, String message) {
        return new VerifyResult(VerifyResult.Status.INVALID, null, null, null,
            List.of(Issue.error(rule, message)));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() || !value.isString() ? null : value.asString();
    }
}
