package com.sza.filler.core.logging

import android.content.Context
import com.sza.core.diagnostics.DiagnosticArchive as CoreDiagnosticArchive
import com.sza.core.diagnostics.DiagnosticBounds
import com.sza.core.diagnostics.DiagnosticPrivateValues
import com.sza.core.diagnostics.DiagnosticRedactor
import com.sza.core.diagnostics.DiagnosticReportBuilder
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Verifies Filler's `LogExportHelper` integration against `DIAGNOSTIC-REPORT` 0.17 reference vectors
 * (`redaction-lines.json`, `environment-text.json`, `archive-layout.json`) and private-value redaction
 * before compaction (`FILLER-0260`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreDiagnosticsContractParityTest {

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        tempDir = File(context.cacheDir, "core-diag-parity-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `vendored DIAGNOSTIC-REPORT fixtures match PROVENANCE checksums`() {
        val provenance = readResourceText("diagnostic-report/PROVENANCE.txt")
        val rows = provenance.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("sha256 ") }
            .toList()
        assertEquals(3, rows.size)
        for (row in rows) {
            val parts = row.split(Regex("\\s+"))
            assertEquals(3, parts.size)
            val actual = sha256Hex(readResourceBytes("diagnostic-report/${parts[1]}"))
            assertEquals("SHA-256 drift for ${parts[1]}", parts[2], actual)
        }
    }

    @Test
    fun `redaction-lines vectors pass directly and through ZIP export`() {
        val root = JSONObject(readResourceText("diagnostic-report/redaction-lines.json"))
        val cases = root.getJSONArray("cases")
        assertTrue(cases.length() > 0)

        val logLines = StringBuilder()
        val allSecrets = mutableListOf<Pair<String, String>>()
        for (i in 0 until cases.length()) {
            val caseObj = cases.getJSONObject(i)
            val id = caseObj.getString("id")
            val input = caseObj.getString("input")
            val secrets = caseObj.getJSONArray("secrets").toStringList()
            val keep = caseObj.getJSONArray("keep").toStringList()

            val output = DiagnosticRedactor.sanitize(input)
            for (secret in secrets) {
                assertFalse("Case '$id' leaked secret '$secret': $output", output.contains(secret))
                allSecrets += id to secret
            }
            val droppedWhole = secrets.isNotEmpty() &&
                (output.endsWith(DiagnosticRedactor.REDACTED) || output.startsWith("[Diag]"))
            if (!droppedWhole) {
                for (kept in keep) {
                    assertTrue("Case '$id' dropped expected token '$kept': $output", output.contains(kept))
                }
            }
            assertEquals("Case '$id' must be idempotent", output, DiagnosticRedactor.sanitize(output))
            logLines.append(input).append('\n')
        }

        val sampleFile = File(tempDir, "filler_vectors.log").apply { writeText(logLines.toString()) }
        val out = ByteArrayOutputStream()
        LogExportHelper.writeArchiveToStream(context, out, listOf(sampleFile))
        val exported = readZipEntries(out.toByteArray()).getValue(sampleFile.name)
        for ((id, secret) in allSecrets) {
            assertFalse("ZIP export leaked secret '$secret' from case '$id'", exported.contains(secret))
        }
    }

    @Test
    fun `environment-text reader cases and Filler environment producer obey contract`() {
        val root = JSONObject(readResourceText("diagnostic-report/environment-text.json"))
        val linePattern = Regex(root.getString("linePattern"))
        val forbiddenPatterns = root.getJSONArray("forbiddenPatterns").toStringList().map { Regex(it) }
        val readerCases = root.getJSONArray("readerCases")

        for (i in 0 until readerCases.length()) {
            val caseObj = readerCases.getJSONObject(i)
            val id = caseObj.getString("id")
            val text = caseObj.getString("text")
            val expected = caseObj.getJSONObject("expected")
            val expectedSchema = expected.getInt("schemaVersion")
            val expectedValuesObj = expected.getJSONObject("values")
            val expectedValues = LinkedHashMap<String, String>()
            for (key in expectedValuesObj.keys()) {
                expectedValues[key] = expectedValuesObj.getString(key)
            }

            val parsed = CoreDiagnosticArchive.parseEnvironmentText(text, knownKeys = expectedValues.keys)
            assertEquals("schemaVersion mismatch for $id", expectedSchema, parsed.schemaVersion)
            assertEquals("values mismatch for $id", expectedValues, parsed.values)
            if (id == "unavailable-family") {
                assertNull(CoreDiagnosticArchive.parseMetricCount(parsed.values["history_entries"]))
                assertNull(CoreDiagnosticArchive.parseMetricCount(parsed.values["catalog_last_checked_utc"]))
            }
        }

        val produced = LogExportHelper.environmentSummary(context, nowEpochMillis = 1_798_371_300_000L)
        val lines = produced.lineSequence().filter { it.isNotEmpty() }.toList()
        assertEquals("schema_version=1", lines.first())
        for (line in lines) {
            assertTrue("environment.txt line violates linePattern: $line", linePattern.matches(line))
            for (forbidden in forbiddenPatterns) {
                assertFalse("environment.txt line matches forbidden pattern ${forbidden.pattern}: $line", forbidden.containsMatchIn(line))
            }
        }
    }

    @Test
    fun `archive-layout rules hold for names, entries, and markers`() {
        val root = JSONObject(readResourceText("diagnostic-report/archive-layout.json"))
        val namePattern = Regex(root.getString("namePattern"))
        val validNames = root.getJSONArray("validNames").toStringList()
        val invalidNames = root.getJSONArray("invalidNames").toStringList()
        val requiredAnyOf = root.getJSONArray("requiredAnyOf").toStringList().toSet()
        val markers = root.getJSONArray("markers")
        val markerPatterns = LinkedHashMap<String, Regex>()
        for (i in 0 until markers.length()) {
            val m = markers.getJSONObject(i)
            val pattern = Regex(m.getString("pattern"))
            assertTrue(pattern.matches(m.getString("sample")))
            markerPatterns[m.getString("id")] = pattern
        }

        for (name in validNames) {
            assertTrue(namePattern.matches(name))
            assertTrue(CoreDiagnosticArchive.matchesArchiveNamePattern(name))
        }
        for (name in invalidNames) {
            assertFalse(namePattern.matches(name))
            assertFalse(CoreDiagnosticArchive.matchesArchiveNamePattern(name))
        }
        val producedName = LogExportHelper.archiveFileName(versionName = "26.1227.1930", nowEpochMillis = 1_798_371_300_000L)
        assertTrue(namePattern.matches(producedName))
        assertTrue(LogExportHelper.isArchiveName(producedName))

        assertTrue(markerPatterns.getValue("compacted").matches(DiagnosticReportBuilder.compactedMarker(10L, 4L, 4L)))
        assertTrue(
            markerPatterns.getValue("omitted").matches(
                DiagnosticReportBuilder.omittedMarker(DiagnosticReportBuilder.OMIT_REASON_ARCHIVE_CAP, 128L),
            ),
        )
        assertTrue(
            markerPatterns.getValue("omitted").matches(
                DiagnosticReportBuilder.omittedMarker(DiagnosticReportBuilder.OMIT_REASON_OVERSIZED_UNTRUSTED, 128L),
            ),
        )
        assertTrue(markerPatterns.getValue("redaction-timeout").matches(DiagnosticRedactor.redactionTimeoutMarker(64L)))

        val log = File(tempDir, "filler_layout.log").apply { writeText("ok=1\n") }
        val out = ByteArrayOutputStream()
        LogExportHelper.writeArchiveToStream(context, out, listOf(log))
        val entryNames = readZipEntries(out.toByteArray()).keys
        assertTrue(entryNames.any { it in requiredAnyOf })
        assertTrue(log.name in entryNames)
    }

    @Test
    fun `private personal values are redacted before compaction in exported ZIP`() {
        val personalValue = "owner-private-device-label-98765"
        val privateValues = DiagnosticPrivateValues().apply { register(personalValue) }
        val log = File(tempDir, "filler_personal.log").apply {
            writeText(
                "start device=$personalValue\n" +
                    ("filler-line-padding-0123456789\n".repeat(12)) +
                    "end device=$personalValue\n",
            )
        }
        val bounds = DiagnosticBounds(maxEntryBytes = 120L, headBytes = 48L, tailBytes = 48L)
        val out = ByteArrayOutputStream()
        LogExportHelper.writeArchiveToStream(
            context,
            out,
            listOf(log),
            bounds = bounds,
            privateValues = privateValues,
            untrustedPredicate = { false },
        )
        val content = readZipEntries(out.toByteArray()).getValue(log.name)
        assertTrue(content.contains("[Diag] LOG COMPACTED"))
        assertFalse(content.contains(personalValue))
        assertTrue(content.contains(DiagnosticRedactor.REDACTED))
    }

    private fun JSONArray.toStringList(): List<String> = (0 until length()).map { getString(it) }

    private fun readZipEntries(bytes: ByteArray): LinkedHashMap<String, String> {
        val entries = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
            }
        }
        return entries
    }

    private fun readResourceBytes(path: String): ByteArray {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream(path)) {
            "Missing test resource: $path"
        }
        return stream.use { it.readBytes() }
    }

    private fun readResourceText(path: String): String = readResourceBytes(path).toString(Charsets.UTF_8)

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
