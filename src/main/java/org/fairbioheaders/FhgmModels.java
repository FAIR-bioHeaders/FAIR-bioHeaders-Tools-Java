/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import java.util.List;
import java.util.Map;

/**
 * The FHGM draft's model-level checks (rules K1-K6), run by the shared engine against its copy of
 * the pinned development contracts.
 *
 * <p>An FHGM record is not a file header: the records ride inside an FHGFF3 header under one
 * extension key ({@code x-fhgm-models}, FORMAT.md R15), and the file stays routed by its own
 * FHGFF3 citation. {@link #check} is available only after the explicit opt-in ({@link Options})
 * and is not a claim that FHGM is supported.
 *
 * <ul>
 *   <li><b>B1 boundary</b> - the file must already satisfy its released FHGFF3 contract and its
 *       checksum. A rejection here says nothing about a model.</li>
 *   <li><b>K1 transport</b> - a carrier the draft accepts, with a non-empty array of records.</li>
 *   <li><b>K2 record shape</b> - every record against the draft's record contract.</li>
 *   <li><b>K3 identity</b> - one {@code modelId} per snapshot, compared after NFC.</li>
 *   <li><b>K4 targeting</b> - {@code featureId} names exactly one root-level gene row.</li>
 *   <li><b>K5 reference</b> - the record's reference agrees with the file's genome link.</li>
 *   <li><b>K6 pointer</b> - a {@code predecessor} resolves in the snapshots the caller
 *       supplied, and only those.</li>
 * </ul>
 *
 * <p>A resolvable pointer establishes a predecessor record: not curator acceptance, not a correct
 * model, and not biological validity.
 */
public final class FhgmModels {

    /** The extension key the records ride under. */
    static final String MODELS_KEY = "x-fhgm-models";

    /** The record contract the engine carries: FHGM-Specification commit and file digest. */
    static final String COMMIT = "06176262f9824f26d974a15d8feeebde1fbeb0a8";
    static final String SHA256 = "b7075e5872e0a5ffce5ae61c590ce182f1f219fa269413cad3b1a966753cfeae";

    /** The model-layer verdict for one file. */
    public enum State {
        PASS,
        REJECT
    }

    /** One revision pointer's verdict. */
    public enum PointerVerdict {
        RESOLVABLE,
        UNRESOLVABLE
    }

    /**
     * The outcome for one file. {@code pointers} has a verdict for each record that names a
     * predecessor, up to the first that does not resolve; a history nobody supplied is
     * {@link PointerVerdict#UNRESOLVABLE}.
     */
    public record Report(State state, VerifyResult carrier, List<Issue> issues,
                         List<String> modelIds, Map<String, PointerVerdict> pointers,
                         List<Issue> draftWarnings) {

        public boolean passed() {
            return state == State.PASS && carrier.isValid();
        }
    }

    private final Options options;

    /**
     * Opens the FHGM model layer.
     *
     * @throws IllegalStateException when the options do not enable the FHGM draft
     */
    public static FhgmModels open(Options options) {
        return new FhgmModels(options);
    }

    /** As {@link #open}. */
    public FhgmModels(Options options) {
        if (!options.draftEnabled("FHGM")) {
            throw new IllegalStateException("FHGM is an unreleased draft and its lane is not opted"
                + " in: pass Options.builder().enableDraft(\"FHGM\").build() (or the"
                + " org.fairbioheaders.experimental.drafts property). Reading pinned draft bytes is"
                + " never the default behaviour.");
        }
        this.options = options;
    }

    /** The options this instance was opened with. */
    public Options options() {
        return options;
    }

    /** The extension key the records ride under. */
    public String modelsKey() {
        return MODELS_KEY;
    }

    /** The FHGM-Specification commit of the record contract that is read. */
    public String pinnedCommit() {
        return COMMIT;
    }

    /** The SHA-256 of the record contract that is read. */
    public String pinnedSha256() {
        return SHA256;
    }

    /**
     * Check the records one FHGFF3 file carries.
     *
     * @param data         the file's decompressed bytes
     * @param predecessors the prior snapshot files the caller supplies for pointer resolution;
     *                     nothing else is consulted, and a pointer to anything outside this list is
     *                     unresolvable
     */
    public Report check(byte[] data, List<byte[]> predecessors) {
        VerifyResult base = new BioHeaders(options).verify(data, Kind.GFF3);
        if (base.metadata() == null) {
            return new Report(State.REJECT, base, List.of(), List.of(), Map.of(), List.of());
        }
        Issue draft = Issue.warning("V7", "FHGM is read against an unreleased draft: "
            + "FAIR-bioHeaders/FHGM-Specification at commit " + COMMIT + " (sha256 " + SHA256
            + "); this is not a released schema. FHGM records are read inside an FHGFF3 header"
            + " under '" + MODELS_KEY + "', which the carrier contract admits as an extension"
            + " field (FORMAT.md R15)");
        DraftLog.draft(draft.message());
        if (!base.isValid()) {
            return new Report(State.REJECT, base, List.of(Issue.error("B1", "the enclosing file does"
                + " not satisfy the released FHGFF3 base schema and its exact-byte checksum, so no"
                + " FHGM verdict exists: " + base.errors())), List.of(), Map.of(), List.of(draft));
        }
        return SharedEngine.models(data, predecessors, MODELS_KEY, base, List.of(draft));
    }
}
