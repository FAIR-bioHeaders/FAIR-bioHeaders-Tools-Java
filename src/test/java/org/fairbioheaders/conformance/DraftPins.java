/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders.conformance;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * The revision of each draft suite these tests are written against, retrieved on 2026-11-18. A
 * checkout with other bytes is reported as drift and its vectors are not run.
 *
 * <p>The contract the engine applies has its own pin, which the V7 warning names. These say which
 * vectors, and the contract beside them, the recorded results are of.
 */
record DraftPins(String suiteCommit, String suiteManifestSha256, List<Contract> contracts) {

    /** One contract file of the draft's repository. */
    record Contract(String path, String commit, String sha256) {
    }

    static final DraftPins FHT = new DraftPins("86438f21c3a17a58334c97aed4955be1a2393522",
        "e5a4a5d027259e29a7e3cfb42da5e1ef07fa78d4a0e604ef73f28b8e5a59a508",
        List.of(new Contract("fht.json", "86438f21c3a17a58334c97aed4955be1a2393522",
            "4156353aa6d077fee2d2c69be4e17859b8e4f81bb10824f3c87f6701de196e7a")));

    static final DraftPins FHGM = new DraftPins("06176262f9824f26d974a15d8feeebde1fbeb0a8",
        "e41f05fd8bb8b8ec175b0192b80832041c84e15c325876aa66a86ba6e59413ce",
        List.of(new Contract("development/model/fhgm-model.schema.json",
                "06176262f9824f26d974a15d8feeebde1fbeb0a8",
                "b7075e5872e0a5ffce5ae61c590ce182f1f219fa269413cad3b1a966753cfeae"),
            new Contract("development/model/fhgm-draft.schema.json",
                "019bc29e32ce225791053dd2ce323bb91f304ce1",
                "533b3120f4a86590f1b60a2175487597c99b646b3d092b7818b1f682c6cecf9b")));

    /** Why the checkout at {@code repository} is not the pinned one, or null when it is. */
    String drift(Path repository, Path manifest) throws java.io.IOException {
        for (Contract contract : contracts) {
            Path live = repository.resolve(contract.path());
            if (!Files.isRegularFile(live)) {
                return "the pinned " + contract.path() + " is not in the checkout at " + live;
            }
            String actual = sha256(Files.readAllBytes(live));
            if (!actual.equals(contract.sha256())) {
                return "the checkout has " + contract.path() + " sha256 " + actual
                    + " but these tests pin " + contract.sha256() + " (commit " + contract.commit()
                    + "); re-pin deliberately before reading drafts";
            }
        }
        String actual = sha256(Files.readAllBytes(manifest));
        return actual.equals(suiteManifestSha256) ? null : "the checkout has " + manifest
            + " sha256 " + actual + " but these tests pin " + suiteManifestSha256
            + " (suite commit " + suiteCommit + ")";
    }

    static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
