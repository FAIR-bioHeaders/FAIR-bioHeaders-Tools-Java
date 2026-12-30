/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import io.github.fairbioheaders.core.FhCore;
import io.github.fairbioheaders.core.FhEngine;
import io.github.fairbioheaders.core.FhException;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Opt-in adapter that verifies FASTA, GFA and GFF3 on the shared Rust engine through its
 * WebAssembly JVM host (Chicory). This class does not implement header rules: it passes the
 * exact decompressed input bytes to the engine, whole or as a stream, and maps the returned
 * report into the historical {@link VerifyResult}/{@link Issue} API.
 *
 * <p>Parent links are compared by {@link ParentLinks} with checksums the engine computes, one
 * streamed parent at a time. The FHT and FHGM draft lanes use the engine's own pinned revisions
 * ({@link #DRAFTS}); any other draft is a structured error, never a silent fallback to the
 * historical reader.
 * The default path in {@link BioHeaders} remains unchanged.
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

    /**
     * The drafts the engine carries. FHGM is at the revision {@code schemas/bundled.json} pins. FHT
     * is one day newer ({@code 4ddda69c}, 2026-11-19): it also refuses repeated parent entries and
     * non-canonical parent checksums. A {@code V7} warning names the revision that was read.
     */
    static final List<String> DRAFTS = List.of("FHT", "FHGM");

    /** The rules about finding the header block and its one checksum line. */
    private static final Set<String> UNREADABLE =
        Set.of("engine", "INPUT.no-header", "R1", "R2", "R5", "R6", "R7", "R10", "G1");

    /** How much of a streamed file is handed to the engine at a time. */
    static final int CHUNK_BYTES = 1 << 20;

    /**
     * Reads the engine's reports. A long number or name in one is the file's own, already inside
     * the engine's limits, so Jackson's limits for untrusted input would refuse valid files.
     */
    private static final ObjectMapper JSON = JsonMapper.builder(JsonFactory.builder()
        .streamReadConstraints(StreamReadConstraints.builder()
            .maxNumberLength(Integer.MAX_VALUE).maxNameLength(Integer.MAX_VALUE)
            .maxStringLength(Integer.MAX_VALUE).build())
        .build()).build();

    private SharedEngine() {
    }

    /**
     * Verify in-memory bytes through the shared engine. A request it does not cover and an engine
     * call failure are structured results, not exceptions.
     */
    static VerifyResult verify(byte[] data, Kind kind, ParentLinks.ParentSource parents,
                               Options options) {
        VerifyResult rejection = preflight(kind, options);
        if (rejection != null) {
            return rejection;
        }
        Objects.requireNonNull(data, "data");
        if (Gunzip.isGzip(data)) {
            return stillGzip(kind);
        }
        return withParents(logged(call(options,
            engine -> engine.verify(data, FhCore.OP_VERIFY, container(kind)))), parents);
    }

    /**
     * Verify a stream of decompressed bytes through the shared engine, {@link #CHUNK_BYTES} at a
     * time, so memory use does not grow with the file. The caller runs {@link #preflight} first
     * and closes the stream.
     *
     * @throws IOException when the stream cannot be read
     */
    static VerifyResult verify(InputStream in, Kind kind, ParentLinks.ParentSource parents,
                               Options options) throws IOException {
        return withParents(logged(stream(in, kind, options)), parents);
    }

    private static VerifyResult stream(InputStream in, Kind kind, Options options)
            throws IOException {
        return call(options, engine -> {
            try {
                return engine.verify(in, FhCore.OP_VERIFY, container(kind), CHUNK_BYTES);
            } catch (UncheckedIOException e) {
                throw e.getCause(); // a stream may report a failed read this way too
            }
        });
    }

    /** One engine operation returning a report; {@code X} is what its input can throw. */
    private interface Operation<X extends Exception> {
        String report(FhEngine engine) throws X;
    }

    private static <X extends Exception> VerifyResult call(Options options, Operation<X> operation)
            throws X {
        try (EnginePool.Lease lease = EnginePool.borrow(engineOptions(options))) {
            VerifyResult result = mapReport(operation.report(lease.engine()));
            if (!result.hasRule("engine")) {
                lease.keep();
            }
            return result;
        } catch (FhException e) {
            return failure(e);
        } catch (RuntimeException e) {
            return invalid("engine", "shared-engine call failed: "
                + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /** In-memory input is decompressed bytes; the engine alone would inflate a layer unasked. */
    private static VerifyResult stillGzip(Kind kind) {
        return invalid(kind == Kind.GFF3 ? "G1" : "R2", "the bytes are still gzip: pass decompressed bytes, or the file itself"
            + " to verifyFile");
    }

    /**
     * Whether {@code result} is of a file whose header block or checksum line could not be read,
     * so that no checksum it states or computes stands for the file.
     */
    private static boolean unreadable(VerifyResult result) {
        return result.computedChecksum() == null || result.errors().stream().map(Issue::rule)
            .anyMatch(rule -> UNREADABLE.contains(rule) || rule.startsWith("LIMIT.header-"));
    }

    /** Whether the header block was read but its YAML was not (R8, R12, R13, the YAML limits). */
    private static boolean unreadableYaml(VerifyResult result) {
        return result.errors().stream().map(Issue::rule).anyMatch(rule ->
            rule.equals("R8") || rule.equals("R12") || rule.equals("R13") || rule.startsWith("YAML.")
                || rule.startsWith("LIMIT."));
    }

    /**
     * The engine's options: its FHT draft lane, when the caller opened it here. FHGM has no lane:
     * a file never cites it, so on either reader it changes only {@link FhgmModels}.
     */
    private static String engineOptions(Options options) {
        return options.draftEnabled("FHT") ? "{\"draft_lanes\":[\"fht\"]}" : "";
    }

    /** {@code result}, with every rule V7 warning also sent to {@link DraftLog}. */
    private static VerifyResult logged(VerifyResult result) {
        for (Issue warning : result.warnings()) {
            if (warning.rule().equals("V7")) {
                DraftLog.draft(warning.message());
            }
        }
        return result;
    }

    /**
     * {@code result} with a verdict for each {@code derivedFrom} link, where the caller supplied
     * parents and the record was read and its contract could be selected for its container. As in
     * the default reader, the caller's parents are not consulted for any other record.
     */
    private static VerifyResult withParents(VerifyResult result, ParentLinks.ParentSource parents) {
        if (parents == null || result.metadata() == null || result.hasRule("R17")
                || unreadable(result) || unreadableYaml(result)
                || result.status() == VerifyResult.Status.UNSUPPORTED_VERSION) {
            return result;
        }
        List<ParentLinks.Verdict> verdicts =
            ParentLinks.check(result.metadata(), parents, SharedEngine::parentChecksum);
        List<Issue> failed = ParentLinks.issues(verdicts);
        List<Issue> issues = new ArrayList<>(result.issues());
        issues.addAll(failed);
        return new VerifyResult(failed.isEmpty() ? result.status() : VerifyResult.Status.INVALID,
            result.statedChecksum(), result.computedChecksum(), result.metadata(), issues, verdicts);
    }

    /**
     * The checksum the engine computes for a parent file. Only the bytes matter here: a parent
     * whose header can be read but whose record is invalid still has one.
     *
     * @throws IllegalArgumentException when the parent is not a readable headed file
     * @throws UncheckedIOException when a path-backed parent cannot be read
     * @throws IllegalStateException when the engine itself failed, which says nothing of the file
     */
    private static String parentChecksum(ParentLinks.Parent parent) {
        Options released = Options.defaults();
        VerifyResult result;
        if (parent.file() == null) {
            result = verify(parent.data(), parent.kind(), null, released);
        } else {
            try (InputStream in = BioHeaders.openForEngine(parent.file())) {
                result = stream(in, parent.kind(), released);
            } catch (IOException e) {
                throw new UncheckedIOException("cannot read parent file " + parent.file(), e);
            }
        }
        if (result.hasRule("engine")) {
            throw new IllegalStateException("cannot hash the supplied parent file: " + result.errors());
        }
        if (unreadable(result)) {
            throw new IllegalArgumentException("the supplied parent file is not a readable headed "
                + parent.kind() + " file: " + result.errors());
        }
        return result.computedChecksum();
    }

    /**
     * The FHGM model checks on the engine, against its copy of the pinned draft contracts, as a
     * {@link FhgmModels.Report}. {@code carrier} is the file's own verdict from {@link #verify}.
     *
     * <p>The rules about the file itself come first, then each predecessor in order: one that is no
     * valid FHGFF3 file is a {@code B1} rejection carrying that predecessor's verdict. An engine
     * failure is an {@code engine} rejection, which says nothing of any file.
     */
    static FhgmModels.Report models(byte[] data, List<byte[]> predecessors, String modelsKey,
                                    VerifyResult carrier, List<Issue> warnings) {
        int supplied = 0;
        while (predecessors != null && supplied < predecessors.size()
                && predecessors.get(supplied) != null) {
            supplied++;
        }
        List<byte[]> priors = supplied == 0 ? List.of() : predecessors.subList(0, supplied);
        FhgmModels.Report report;
        try (EnginePool.Lease lease = EnginePool.borrow("")) {
            report = models(lease.engine(), data, priors, modelsKey, carrier, warnings);
            if (report.issues().stream().noneMatch(issue -> issue.rule().equals("engine"))) {
                lease.keep();
            }
        } catch (FhException e) {
            report = rejected(carrier, failure(e).issues(), warnings);
        } catch (RuntimeException e) {
            report = rejected(carrier, List.of(Issue.error("engine", "shared-engine call failed: "
                + e.getClass().getSimpleName() + ": " + e.getMessage())), warnings);
        }
        if ((predecessors == null || supplied < predecessors.size()) && !stands(report)) {
            throw new NullPointerException("predecessor");
        }
        return report;
    }

    /** Whether {@code report} is a rejection that more history cannot change: any but K6. */
    private static boolean stands(FhgmModels.Report report) {
        return report.state() == FhgmModels.State.REJECT
            && !report.issues().get(0).rule().equals("K6");
    }

    private static FhgmModels.Report models(FhEngine engine, byte[] data, List<byte[]> predecessors,
                                            String modelsKey, VerifyResult carrier,
                                            List<Issue> warnings) {
        FhgmModels.Report own = checkModels(engine, data, List.of(), modelsKey, carrier, warnings);
        if (predecessors.isEmpty() || stands(own)) {
            return own;
        }
        for (int i = 0; i < predecessors.size(); i++) {
            byte[] prior = predecessors.get(i);
            VerifyResult base = Gunzip.isGzip(prior) ? stillGzip(Kind.GFF3)
                : mapReport(engine.verify(prior, FhCore.OP_VERIFY, FhCore.C_GFF3));
            if (base.isValid()) {
                continue;
            }
            if (base.hasRule("engine")) {
                return rejected(carrier, base.errors(), warnings);
            }
            FhgmModels.Report before = i == 0 ? own : checkModels(engine, data,
                predecessors.subList(0, i), modelsKey, carrier, warnings);
            return stands(before) ? before : new FhgmModels.Report(FhgmModels.State.REJECT, base,
                List.of(Issue.error("B1", "a supplied predecessor snapshot fails the base FHGFF3"
                    + " schema or its own checksum: " + base.errors())), own.modelIds(), Map.of(),
                warnings);
        }
        return checkModels(engine, data, predecessors, modelsKey, carrier, warnings);
    }

    private static FhgmModels.Report checkModels(FhEngine engine, byte[] data,
                                                 List<byte[]> predecessors, String modelsKey,
                                                 VerifyResult carrier, List<Issue> warnings) {
        JsonNode document = JSON.readTree(engine.fhgmCheckModels(data, predecessors, true, "draft"));
        JsonNode report = document.path("report");
        if (!"report".equals(text(document, "status")) || !report.isObject()) {
            String reason = text(document.path("raised"), "message");
            if (reason == null) {
                reason = text(document.path("diagnostic"), "message");
            }
            return rejected(carrier, List.of(Issue.error("engine", "shared-engine gave no FHGM"
                + " report (" + text(document, "status") + "): " + reason)), warnings);
        }
        boolean pass = "pass".equals(text(report, "model"));
        List<Issue> issues = new ArrayList<>();
        if (!pass) {
            String rule = text(report, "rule");
            String reason = text(report, "reason");
            issues.add(Issue.error(rule == null ? "engine" : rule,
                reason == null ? "shared-engine rejected the models without a reason" : reason));
        }
        // An identity is only one the contract accepted: listed once K1-K5 passed for this file.
        List<String> ids = new ArrayList<>();
        if ("pass".equals(text(report.path("rules").path("K5"), "status"))) {
            carrier.metadata().path(modelsKey).forEach(model -> ids.add(model.path("modelId").asString()));
        }
        Map<String, FhgmModels.PointerVerdict> pointers = new LinkedHashMap<>();
        for (JsonNode pointer : report.path("pointers")) {
            boolean resolvable = "resolvable".equals(text(pointer, "verdict"));
            pointers.put(text(pointer, "modelId"), resolvable
                ? FhgmModels.PointerVerdict.RESOLVABLE : FhgmModels.PointerVerdict.UNRESOLVABLE);
            if (!resolvable) {
                break; // the first unresolvable pointer rejects the file; later ones are not listed
            }
        }
        return new FhgmModels.Report(pass ? FhgmModels.State.PASS : FhgmModels.State.REJECT, carrier,
            issues, ids, pointers, warnings);
    }

    private static FhgmModels.Report rejected(VerifyResult carrier, List<Issue> issues,
                                              List<Issue> warnings) {
        return new FhgmModels.Report(FhgmModels.State.REJECT, carrier, issues, List.of(), Map.of(),
            warnings);
    }

    /** The engine's container for a {@link Kind}. */
    private static int container(Kind kind) {
        return switch (kind) {
            case FASTA -> FhCore.C_FASTA;
            case GFA -> FhCore.C_GFA;
            case GFF3 -> FhCore.C_GFF3;
        };
    }

    /** Structured rejection for a request the engine path does not cover, or null when it does. */
    static VerifyResult preflight(Kind kind, Options options) {
        Objects.requireNonNull(kind, "kind");
        for (String draft : options.draftSelection()) {
            if (!DRAFTS.contains(draft)) {
                return invalid("engine", "the shared-engine path has no " + draft + " draft lane"
                    + " (it has " + String.join(" and ", DRAFTS) + "); use the default historical"
                    + " reader");
            }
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
        } else if ("invalid".equals(outcome) || "limit".equals(outcome)) {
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
