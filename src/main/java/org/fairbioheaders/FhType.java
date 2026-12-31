/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import java.util.Locale;

/** The released FAIR-bioHeaders header types. */
public enum FhType {

    /** The reference-genome header, in FASTA and GFA. */
    FHR,
    /** The protein-set header, in FASTA. */
    FHP,
    /** The annotation header, in GFF3. */
    FHGFF3,
    /** The transcriptome header, in FASTA. */
    FHT;

    /** Lower-case name as it appears in schema URLs, for example {@code fhgff3}. */
    public String urlKey() {
        return name().toLowerCase(Locale.ROOT);
    }
}
