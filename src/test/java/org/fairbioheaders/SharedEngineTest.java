/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.fairbioheaders.core.FhCore;
import io.github.fairbioheaders.core.FhEngine;
import io.github.fairbioheaders.core.FhException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Acceptance for the shared Rust engine through its Chicory JVM host
 * ({@link SharedEngine}). The tests pin the installed artifact, embedded module, engine
 * provenance and fixture bytes; exercise valid, mismatched, malformed, unsupported, gzip,
 * empty, multi-chunk and not-yet-covered requests; require byte preservation and structured errors; and check
 * the engine handle is released after each call. They never change the historical reader or its
 * golden; {@link DefaultBehaviorGoldenTest} continues to pin that path independently.
 */
class SharedEngineTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String FIXTURE_ROOT = "/shared-engine/";

    /** Fixture identities, recorded on 2026-12-18 from the pinned shared-engine probe set. */
    private static final Map<String, String[]> FIXTURES = new LinkedHashMap<>();

    static {
        FIXTURES.put("fasta-lf.fhr.fasta", new String[] {
            "efef6823d5418b62b927a11e063f5b37d6b75dd5bf26ef1dfd31daa1c7ff3395", "581"});
        FIXTURES.put("mismatch.fhr.fasta", new String[] {
            "f2c23b4d684aad4fddfd75e9a2a27571c85049f3e998430b7d8ad22f25fc42b0", "581"});
        FIXTURES.put("malformed.fhr.fasta", new String[] {
            "941f4ac57fb884a03896bc64de12808785c7704ff4af080382464d2495b6cdd4", "51"});
        FIXTURES.put("unsupported.fhr.fasta", new String[] {
            "bb077a476127a0d23380f8e5500b4e90357ea4a6711568e1d2898d065e5c7ada", "581"});
        FIXTURES.put("no-header.fasta", new String[] {
            "1ed4d0cd44166d3cc0c7b17b8efe29145b5d82980fdbe16b75f38cf61bf734d5", "8"});
        FIXTURES.put("gzip-valid.fasta.gz", new String[] {
            "d481102ab006de821fbbf057ed168bb0b2556a7750ce9c820677e03db1c707e0", "367"});
    }

    private static final String VALID_CHECKSUM = "Z1p/siczUlN/N+lDB5Kg6vFRrztGErgLw9H4MfVfZeU=";
    private static final String MISMATCH_COMPUTED = "5jJb0ceDBS6Vd/XPh51XNs2wzM4lRFpbqy/1cjUchWA=";
    private static final String UNSUPPORTED_COMPUTED = "xBLVOAlwB5ee8SQCnLOppc3AzoAeUYeaA+8kwOryRzU=";

    private static byte[] resource(String name) {
        try (InputStream in = SharedEngineTest.class.getResourceAsStream(FIXTURE_ROOT + name)) {
            assertNotNull(in, "missing test resource " + FIXTURE_ROOT + name);
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static BioHeaders shared(Options options) {
        return new BioHeaders(options);
    }

    private static Options sharedOptions() {
        return Options.builder().enableSharedEngine(true).build();
    }

    @Test
    void pinnedArtifactAndEmbeddedModuleIdentitiesMatchTheInstalledRelease() throws Exception {
        Path jar;
        try {
            jar = Path.of(FhCore.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
        assertTrue(Files.isRegularFile(jar) && jar.getFileName().toString().endsWith(".jar"),
            "the shared engine must be executed from the installed release jar, got " + jar);
        assertEquals(SharedEngine.JAR_SHA256, sha256(Files.readAllBytes(jar)),
            "installed core-wasm jar digest differs from the pinned release asset");

        try (InputStream wasm = FhCore.class.getResourceAsStream("/io/github/fairbioheaders/core/fhcore.wasm");
             InputStream wasmSha = FhCore.class.getResourceAsStream(
                 "/io/github/fairbioheaders/core/FhcoreModule.wasm.sha256");
             InputStream pom = FhCore.class.getResourceAsStream(
                 "/META-INF/maven/io.github.fair-bioheaders/fair-bioheaders-core-wasm/pom.properties")) {
            assertNotNull(wasm, "bundled fhcore.wasm resource is missing from the jar");
            assertNotNull(wasmSha, "bundled FhcoreModule.wasm.sha256 resource is missing");
            assertNotNull(pom, "bundled core-wasm pom.properties is missing");
            byte[] wasmBytes = wasm.readAllBytes();
            assertEquals(5_676_991, wasmBytes.length, "pinned embedded wasm size");
            assertEquals(SharedEngine.MODULE_SHA256, sha256(wasmBytes),
                "embedded wasm digest differs from the pinned core-v0.10.0-SNAPSHOT module");
            assertEquals(SharedEngine.MODULE_SHA256,
                new String(wasmSha.readAllBytes(), StandardCharsets.UTF_8).trim(),
                "the jar's recorded module digest differs from the pinned digest");
            String properties = new String(pom.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(properties.contains("version=0.11.0"), properties);
            assertTrue(properties.contains("artifactId=fair-bioheaders-core-wasm"), properties);
        }
    }

    @Test
    void fixturesMatchTheirPinnedPreexecutionDigests() {
        for (Map.Entry<String, String[]> entry : FIXTURES.entrySet()) {
            byte[] bytes = resource(entry.getKey());
            assertEquals(Integer.parseInt(entry.getValue()[1]), bytes.length,
                entry.getKey() + " size");
            assertEquals(entry.getValue()[0], sha256(bytes), entry.getKey() + " SHA-256");
        }
    }

    @Test
    void engineInfoReportsThePinnedProvenance() {
        try (FhEngine engine = FhCore.load().engine()) {
            JsonNode info = JSON.readTree(engine.info());
            assertEquals(SharedEngine.ENGINE_VERSION, info.get("engine_version").asString());
            assertEquals(SharedEngine.ABI_VERSION, info.get("abi_version").asString());
            assertEquals(SharedEngine.WASM_INTERFACE, info.get("wasm_interface").asString());
            JsonNode provenance = info.get("provenance");
            assertEquals(SharedEngine.ENGINE_VERSION, provenance.get("engine_version").asString());
            assertEquals(SharedEngine.ABI_VERSION, provenance.get("abi_version").asString());
            assertEquals(SharedEngine.BUNDLE_ID, provenance.get("bundle_id").asString());
            assertEquals(SharedEngine.BUNDLE_MANIFEST_SHA256,
                provenance.get("bundle_manifest_sha256").asString());
            assertEquals(SharedEngine.SPEC_COMMIT, provenance.get("spec_commit").asString());
            assertEquals(SharedEngine.PROFILE_ID, provenance.get("profile_id").asString());
            assertEquals(SharedEngine.PROFILE_SHA256, provenance.get("profile_sha256").asString());
        }
    }

    @Test
    void validFastaVerifiesWithTheSameMetadataAndChecksumsAsTheDefaultReader() {
        byte[] bytes = resource("fasta-lf.fhr.fasta");
        VerifyResult sharedResult = shared(sharedOptions()).verify(bytes, Kind.FASTA);
        VerifyResult nativeResult = new BioHeaders(Options.builder().enableSharedEngine(false).build()).verify(bytes, Kind.FASTA);

        assertEquals(VerifyResult.Status.VALID, sharedResult.status());
        assertTrue(sharedResult.isValid());
        assertTrue(sharedResult.issues().isEmpty(), () -> "unexpected issues: " + sharedResult.issues());
        assertEquals(VALID_CHECKSUM, sharedResult.statedChecksum());
        assertEquals(VALID_CHECKSUM, sharedResult.computedChecksum());
        assertEquals("https://w3id.org/fair-bioheaders/fhr/v0.4.0",
            sharedResult.metadata().get("schema").asString());
        assertEquals("Synthetic FHR conformance genome",
            sharedResult.metadata().get("genome").asString());
        assertEquals(nativeResult.status(), sharedResult.status());
        assertEquals(nativeResult.statedChecksum(), sharedResult.statedChecksum());
        assertEquals(nativeResult.computedChecksum(), sharedResult.computedChecksum());
        assertEquals(JSON.writeValueAsString(nativeResult.metadata()),
            JSON.writeValueAsString(sharedResult.metadata()));
    }

    @Test
    void checksumMismatchIsAStructuredR3Error() {
        VerifyResult result = shared(sharedOptions()).verify(resource("mismatch.fhr.fasta"), Kind.FASTA);
        assertEquals(VerifyResult.Status.INVALID, result.status());
        assertEquals(VALID_CHECKSUM, result.statedChecksum());
        assertEquals(MISMATCH_COMPUTED, result.computedChecksum());
        assertTrue(result.hasRule("R3"), () -> result.issues().toString());
        assertEquals(1, result.errors().size(), () -> result.issues().toString());
        assertEquals("R3", result.errors().get(0).rule());
        assertEquals("Checksum verification failed", result.errors().get(0).message());
        assertNotNull(result.metadata(), "the header YAML still loaded");
    }

    @Test
    void malformedAndHeaderlessInputsAreStructuredInvalidNotExceptions() {
        VerifyResult malformed = shared(sharedOptions()).verify(resource("malformed.fhr.fasta"), Kind.FASTA);
        assertEquals(VerifyResult.Status.INVALID, malformed.status());
        assertNull(malformed.statedChecksum());
        assertNull(malformed.computedChecksum());
        assertNull(malformed.metadata());
        assertTrue(malformed.hasRule("YAML.syntax"), () -> malformed.issues().toString());
        assertTrue(malformed.hasRule("R2"), () -> malformed.issues().toString());

        VerifyResult noHeader = shared(sharedOptions()).verify(resource("no-header.fasta"), Kind.FASTA);
        assertEquals(VerifyResult.Status.INVALID, noHeader.status());
        assertTrue(noHeader.hasRule("INPUT.no-header"), () -> noHeader.issues().toString());
        assertNull(noHeader.metadata());

        VerifyResult empty = shared(sharedOptions()).verify(new byte[0], Kind.FASTA);
        assertEquals(VerifyResult.Status.INVALID, empty.status());
        assertTrue(empty.hasRule("INPUT.no-header"), () -> empty.issues().toString());
    }

    @Test
    void unsupportedSchemaVersionRemainsUnsupported() {
        VerifyResult result = shared(sharedOptions()).verify(resource("unsupported.fhr.fasta"), Kind.FASTA);
        assertEquals(VerifyResult.Status.UNSUPPORTED_VERSION, result.status());
        assertFalse(result.isValid());
        assertEquals(VALID_CHECKSUM, result.statedChecksum());
        assertEquals(UNSUPPORTED_COMPUTED, result.computedChecksum());
        assertTrue(result.hasRule("V4"), () -> result.issues().toString());
        assertTrue(result.hasRule("R3"), () -> result.issues().toString());
        assertEquals("https://w3id.org/fair-bioheaders/fhr/v9.9.9",
            result.metadata().get("schema").asString());
    }

    @Test
    void aFileOfAnotherContainerIsInvalidAndNeverFallsBack(@TempDir Path dir) throws IOException {
        byte[] fasta = resource("fasta-lf.fhr.fasta");
        BioHeaders reader = shared(sharedOptions());
        for (Map.Entry<String, Kind> other
                : Map.of("genome.gfa", Kind.GFA, "genes.fhr.gff3", Kind.GFF3).entrySet()) {
            VerifyResult direct = reader.verify(fasta, other.getValue());
            assertEquals(VerifyResult.Status.INVALID, direct.status());
            assertTrue(direct.hasRule("INPUT.no-header"),
                () -> "the engine's own label, not the historical reader's: " + direct.issues());
            assertNull(direct.metadata(), "FASTA header lines are not a " + other.getValue() + " header");

            Path file = dir.resolve(other.getKey());
            Files.write(file, fasta);
            assertSameResult(direct, reader.verifyFile(file));
        }
    }

    private static void assertSameResult(VerifyResult want, VerifyResult got) {
        assertEquals(want.status(), got.status());
        assertEquals(want.statedChecksum(), got.statedChecksum());
        assertEquals(want.computedChecksum(), got.computedChecksum());
        assertEquals(want.metadata(), got.metadata());
        assertEquals(want.issues().toString(), got.issues().toString());
    }

    @Test
    void aFileLongerThanOneChunkVerifiesAsAStream(@TempDir Path dir) throws IOException {
        byte[] header = resource("fasta-lf.fhr.fasta");
        byte[] line = "ACGTACGTACGTACGTACGTACGTACGTACGTACGTACGTACGTACGTACGTACGTACG\n"
            .getBytes(StandardCharsets.US_ASCII);
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        bytes.write(header);
        while (bytes.size() <= 2 * SharedEngine.CHUNK_BYTES + 12_345) {
            bytes.write(line);
        }
        BioHeaders historical = new BioHeaders(Options.builder().enableSharedEngine(false).build());
        String computed = historical.verify(bytes.toByteArray(), Kind.FASTA).computedChecksum();
        byte[] valid = bytes.toString(StandardCharsets.US_ASCII).replace(VALID_CHECKSUM, computed)
            .getBytes(StandardCharsets.US_ASCII);

        Path plain = dir.resolve("long.fhr.fasta");
        Files.write(plain, valid);
        Path gzip = dir.resolve("long.fhr.fasta.gz");
        try (java.util.zip.GZIPOutputStream out =
                 new java.util.zip.GZIPOutputStream(Files.newOutputStream(gzip))) {
            out.write(valid);
        }
        for (Path file : List.of(plain, gzip)) {
            VerifyResult result = shared(sharedOptions()).verifyFile(file);
            assertEquals(VerifyResult.Status.VALID, result.status(), () -> result.issues().toString());
            assertEquals(computed, result.computedChecksum());
        }

        valid[valid.length - 2] = 'N';
        Files.write(plain, valid);
        assertTrue(shared(sharedOptions()).verifyFile(plain).hasRule("R3"),
            "a change in the last chunk is covered by the checksum");

        byte[] whole = Files.readAllBytes(gzip);
        Files.write(gzip, java.util.Arrays.copyOf(whole, whole.length - 8));
        VerifyResult truncated = shared(sharedOptions()).verifyFile(gzip);
        assertEquals(VerifyResult.Status.INVALID, truncated.status());
        assertTrue(truncated.hasRule("R1"), () -> truncated.issues().toString());
    }

    @Test
    void verifyFileDoesNotHoldTheFile(@TempDir Path dir) throws IOException {
        int size = 64 << 20;
        Path file = dir.resolve("large.fhr.fasta");
        byte[] block = new byte[1 << 20];
        java.util.Arrays.fill(block, (byte) 'A');
        try (java.io.OutputStream out = Files.newOutputStream(file)) {
            out.write(resource("fasta-lf.fhr.fasta"));
            for (int i = 0; i < size; i += block.length) {
                out.write(block);
            }
        }
        BioHeaders reader = shared(sharedOptions());
        reader.verify(resource("fasta-lf.fhr.fasta"), Kind.FASTA); // class loading is not measured
        var threads = (com.sun.management.ThreadMXBean)
            java.lang.management.ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        assertTrue(reader.verifyFile(file).hasRule("R3"));
        long allocated = threads.getCurrentThreadAllocatedBytes() - before;
        assertTrue(allocated < size / 2, "reading " + size + " bytes allocated " + allocated);
    }

    @Test
    void onlyOneGzipLayerIsTransport(@TempDir Path dir) throws IOException {
        java.io.ByteArrayOutputStream twice = new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream out = new java.util.zip.GZIPOutputStream(twice)) {
            out.write(resource("gzip-valid.fasta.gz"));
        }
        Path file = dir.resolve("twice.fhr.fasta.gz");
        Files.write(file, twice.toByteArray());
        VerifyResult result = shared(sharedOptions()).verifyFile(file);
        assertEquals(VerifyResult.Status.INVALID, result.status());
        assertTrue(result.hasRule("INPUT.no-header"), () -> result.issues().toString());
        assertEquals(VerifyResult.Status.INVALID,
            new BioHeaders(Options.builder().enableSharedEngine(false).build()).verifyFile(file).status());
    }

    @Test
    void aReadFailurePartWayIsAnIoExceptionNotAVerdict() {
        // More than one chunk, so the engine is already part way through a stream when it fails.
        byte[] header = resource("fasta-lf.fhr.fasta");
        byte[] start = java.util.Arrays.copyOf(header, SharedEngine.CHUNK_BYTES + 12_345);
        java.util.Arrays.fill(start, header.length, start.length, (byte) 'A');
        IOException failure = new IOException("disk went away");
        for (boolean unchecked : new boolean[] {false, true}) {
            InputStream failing = new java.io.SequenceInputStream(
                new java.io.ByteArrayInputStream(start), new InputStream() {
                    @Override
                    public int read() throws IOException {
                        if (unchecked) {
                            throw new UncheckedIOException(failure);
                        }
                        throw failure;
                    }
                });
            IOException e = assertThrows(IOException.class,
                () -> SharedEngine.verify(failing, Kind.FASTA, null, sharedOptions()));
            assertEquals("disk went away", e.getMessage());
        }
    }

    @Test
    void anEmptyFileIsInvalidAsEmptyBytesAre(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("empty.fasta");
        Files.write(file, new byte[0]);
        assertSameResult(shared(sharedOptions()).verify(new byte[0], Kind.FASTA),
            shared(sharedOptions()).verifyFile(file));
    }

    @Test
    void aDraftTheEngineDoesNotHaveIsRefusedNotIgnored(@TempDir Path dir) throws IOException {
        BioHeaders reader = shared(Options.builder().enableSharedEngine(true).enableDraft("PRT").build());
        byte[] fasta = resource("fasta-lf.fhr.fasta");
        Path file = Files.write(dir.resolve("valid.fhr.fasta"), fasta);
        for (VerifyResult result : List.of(reader.verify(fasta, Kind.FASTA), reader.verifyFile(file))) {
            assertEquals(VerifyResult.Status.INVALID, result.status());
            assertEquals("engine", result.errors().get(0).rule());
            assertTrue(result.errors().get(0).message().contains("no PRT draft lane"),
                result.errors().toString());
            assertNull(result.metadata());
        }
    }

    @Test
    void theDraftsTheEngineHasDoNotChangeAReleasedRecord() {
        byte[] fasta = resource("fasta-lf.fhr.fasta");
        for (Options options : List.of(
                Options.builder().enableSharedEngine(true).enableDraftContracts(true).build(),
                Options.builder().enableSharedEngine(true).enableDraft("FHT").build(),
                Options.builder().enableSharedEngine(true).enableDraft("FHGM").build())) {
            assertSameResult(shared(sharedOptions()).verify(fasta, Kind.FASTA),
                shared(options).verify(fasta, Kind.FASTA));
        }
    }

    @Test
    void aDraftReadingNamesTheRevisionTheEngineRead() {
        String record = new String(resource("fasta-lf.fhr.fasta"), StandardCharsets.UTF_8)
            .replaceFirst("schema: \\S+", "schema: " + SchemaBundle.getDefault().draft("FHT").citation());
        VerifyResult result = shared(Options.builder().enableSharedEngine(true).enableDraft("FHT").build())
            .verify(record.getBytes(StandardCharsets.UTF_8), Kind.FASTA);
        Issue v7 = result.warnings().stream().filter(i -> i.rule().equals("V7")).findFirst()
            .orElseThrow(() -> new AssertionError(result.issues().toString()));
        assertTrue(v7.message().contains("4ddda69cbcbb3920a06ab657173c0198672cd7bf"), v7.message());
        assertFalse(shared(sharedOptions()).verify(record.getBytes(StandardCharsets.UTF_8), Kind.FASTA)
            .hasRule("V7"), "no draft is read unless its lane is open");
    }

    @Test
    void gzipTransportAndCorruptGzipAreHandledOnTheSharedPath(@TempDir Path dir) throws IOException {
        byte[] gzip = resource("gzip-valid.fasta.gz");
        Path valid = dir.resolve("valid.fhr.fasta.gz");
        Files.write(valid, gzip);
        VerifyResult ok = shared(sharedOptions()).verifyFile(valid);
        assertEquals(VerifyResult.Status.VALID, ok.status());
        assertEquals(VALID_CHECKSUM, ok.computedChecksum());
        assertTrue(ok.issues().isEmpty(), () -> ok.issues().toString());
        assertArrayEquals(gzip, Files.readAllBytes(valid), "the compressed file was not rewritten");

        byte[] truncated = java.util.Arrays.copyOf(gzip, gzip.length - 8);
        Path broken = dir.resolve("broken.fhr.fasta.gz");
        Files.write(broken, truncated);
        VerifyResult bad = shared(sharedOptions()).verifyFile(broken);
        assertEquals(VerifyResult.Status.INVALID, bad.status());
        assertTrue(bad.hasRule("R1"), () -> bad.issues().toString());
        assertNull(bad.metadata());
        assertArrayEquals(truncated, Files.readAllBytes(broken),
            "the corrupt input file was not rewritten");
    }

    @Test
    void verificationPreservesInputBytesAndFileContents(@TempDir Path dir) throws IOException {
        byte[] original = resource("fasta-lf.fhr.fasta");
        byte[] copy = original.clone();
        shared(sharedOptions()).verify(copy, Kind.FASTA);
        assertArrayEquals(original, copy, "verify(byte[]) must not mutate its input");

        Path file = dir.resolve("valid.fhr.fasta");
        Files.write(file, original);
        String before = sha256(Files.readAllBytes(file));
        shared(sharedOptions()).verifyFile(file);
        assertEquals(before, sha256(Files.readAllBytes(file)),
            "verifyFile must not alter the file's bytes");
    }

    @Test
    void theEngineIsTheDefaultAndTheHistoricalReaderIsAskedFor() {
        byte[] mismatch = resource("mismatch.fhr.fasta");
        String engine = "Checksum verification failed";
        for (BioHeaders reader : List.of(new BioHeaders(), new BioHeaders(Options.defaults()),
                new BioHeaders(new SchemaBundle()), shared(sharedOptions()))) {
            VerifyResult result = reader.verify(mismatch, Kind.FASTA);
            assertEquals(VerifyResult.Status.INVALID, result.status());
            assertEquals(engine, result.errors().get(0).message());
        }
        VerifyResult historical =
            new BioHeaders(Options.builder().enableSharedEngine(false).build()).verify(mismatch, Kind.FASTA);
        assertEquals(VerifyResult.Status.INVALID, historical.status());
        assertTrue(historical.errors().get(0).message().startsWith("checksum mismatch:"),
            "the historical reader keeps its R3 wording: " + historical.errors());
    }

    @Test
    void engineHandleIsReleasedAndDoubleCloseIsSafe() {
        FhEngine engine = FhCore.load().engine();
        assertTrue(engine.handle() > 0);
        assertFalse(engine.info().isEmpty());
        engine.close();
        FhException closed = assertThrows(FhException.class, engine::info);
        assertEquals(2, closed.code());
        assertEquals("invalid-handle", closed.error());
        assertDoesNotThrow(engine::close, "closing a released engine is idempotent");

        // A fresh engine after release still works on the shared path.
        VerifyResult after = shared(sharedOptions()).verify(resource("fasta-lf.fhr.fasta"), Kind.FASTA);
        assertEquals(VerifyResult.Status.VALID, after.status());
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.getName().equals("fhcore-wasm")) {
                assertTrue(thread.isDaemon(), "engine worker threads must not keep the JVM alive");
            }
        }
    }

    @Test
    void reportMappingCoversStructuredErrorsAndWarnings() {
        VerifyResult warning = SharedEngine.mapReport(
            "{\"outcome\":\"valid\",\"diagnostics\":[{\"severity\":\"warning\",\"code\":\"R11\","
                + "\"rule\":\"R11\",\"message\":\"raw record marker\"}],"
                + "\"checksum\":{\"stated\":\"s\",\"computed\":\"s\"},"
                + "\"metadata\":{\"schema\":\"x\"}}");
        assertEquals(VerifyResult.Status.VALID, warning.status());
        assertEquals(1, warning.warnings().size());
        assertEquals("R11", warning.warnings().get(0).rule());
        assertEquals("raw record marker", warning.warnings().get(0).message());
        assertEquals("s", warning.statedChecksum());
        assertEquals("s", warning.computedChecksum());
        assertEquals("x", warning.metadata().get("schema").asString());

        VerifyResult unknownOutcome = SharedEngine.mapReport("{\"outcome\":\"weird\"}");
        assertEquals(VerifyResult.Status.INVALID, unknownOutcome.status());
        assertEquals("engine", unknownOutcome.errors().get(0).rule());
        assertTrue(unknownOutcome.errors().get(0).message().contains("unknown outcome"),
            unknownOutcome.errors().toString());

        VerifyResult invalidWithoutDiagnostic = SharedEngine.mapReport("{\"outcome\":\"invalid\"}");
        assertEquals(VerifyResult.Status.INVALID, invalidWithoutDiagnostic.status());
        assertTrue(invalidWithoutDiagnostic.errors().get(0).message()
            .contains("without an error diagnostic"), invalidWithoutDiagnostic.errors().toString());

        VerifyResult unreadable = SharedEngine.mapReport("{");
        assertEquals(VerifyResult.Status.INVALID, unreadable.status());
        assertTrue(unreadable.errors().get(0).message().contains("unreadable report"),
            unreadable.errors().toString());

        VerifyResult nonObject = SharedEngine.mapReport("[]");
        assertEquals(VerifyResult.Status.INVALID, nonObject.status());
        assertTrue(nonObject.errors().get(0).message().contains("non-object report"),
            nonObject.errors().toString());

        VerifyResult failure = SharedEngine.failure(new FhException(2, "invalid engine handle"));
        assertEquals(VerifyResult.Status.INVALID, failure.status());
        assertEquals("engine", failure.errors().get(0).rule());
        assertTrue(failure.errors().get(0).message().contains("invalid-handle, code 2"),
            failure.errors().toString());
        assertTrue(failure.errors().get(0).message().contains("invalid engine handle"),
            failure.errors().toString());
    }
}
