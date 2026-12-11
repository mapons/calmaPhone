package org.calmaphone.app.core

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * Verify that data_extraction_rules.xml contains both cloud-backup and device-transfer sections,
 * with proper exclusions for sensitive data.
 *
 * The device-transfer section governs device-to-device (D2D) transfer on API 31+. Its includes
 * are exhaustive, so leaving the file domain out keeps the DataStore (PIN hash, activation code,
 * trial timestamps) off the target device during migration.
 */
class DataExtractionRulesTest {

    @Test
    fun dataExtractionRules_hasCloudBackupSection() {
        val xmlContent = readDataExtractionRulesXml()
        assertThat(xmlContent).contains("<cloud-backup>")
        assertThat(xmlContent).contains("</cloud-backup>")
    }

    @Test
    fun dataExtractionRules_hasDeviceTransferSection() {
        val xmlContent = readDataExtractionRulesXml()
        assertThat(xmlContent).contains("<device-transfer>")
        assertThat(xmlContent).contains("</device-transfer>")
    }

    @Test
    fun deviceTransferSection_neverIncludesTheFileDomain() {
        // Includes are exhaustive: listing sharedpref and database means the file domain (the
        // DataStore with the PIN hash, activation code and trial timestamps) does NOT transfer.
        // An explicit <exclude domain="file"> is invalid here (lint FullBackupContent), so the
        // guarantee is the ABSENCE of a file-domain include.
        val xmlContent = readDataExtractionRulesXml()
        val deviceTransferBlock = xmlContent.substringAfter("<device-transfer>")
            .substringBefore("</device-transfer>")

        assertThat(deviceTransferBlock).contains("""<include domain="sharedpref"""")
        assertThat(deviceTransferBlock).doesNotContain("""domain="file"""")
    }

    @Test
    fun cloudBackupSection_includesSharedPrefsAndDatabase() {
        val xmlContent = readDataExtractionRulesXml()
        val cloudBackupBlock = xmlContent.substringAfter("<cloud-backup>")
            .substringBefore("</cloud-backup>")

        assertThat(cloudBackupBlock).contains("""<include domain="sharedpref"""")
        assertThat(cloudBackupBlock).contains("""<include domain="database"""")
    }

    private fun readDataExtractionRulesXml(): String {
        val candidates = listOf(
            "app/src/main/res/xml/data_extraction_rules.xml",
            "src/main/res/xml/data_extraction_rules.xml",
            "./../../../../../app/src/main/res/xml/data_extraction_rules.xml"
        )

        val file = candidates.map { File(it) }.firstOrNull { it.exists() }
            ?: error(
                "data_extraction_rules.xml not found. Tried:\n" +
                    candidates.joinToString("\n") { " - $it" }
            )

        return file.readText()
    }
}
