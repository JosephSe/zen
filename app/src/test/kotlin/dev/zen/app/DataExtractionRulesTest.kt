package dev.zen.app

import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
class DataExtractionRulesTest {
    private val requiredExcludedDomains =
        setOf(
            "root",
            "database",
            "file",
            "sharedpref",
            "external",
            "device_root",
            "device_database",
            "device_file",
            "device_sharedpref",
        )

    @Test
    fun manifest_disablesAllowBackup_andBackupRulesExcludeAllSensitiveDomains() {
        val app = ApplicationProvider.getApplicationContext<ZenApplication>()
        assertThat(app.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
            .isEqualTo(0)

        val parser = app.resources.getXml(R.xml.data_extraction_rules)
        val cloudIncludes = mutableListOf<Pair<String, String>>()
        val cloudExcludes = mutableListOf<Pair<String, String>>()
        val transferIncludes = mutableListOf<Pair<String, String>>()
        val transferExcludes = mutableListOf<Pair<String, String>>()

        var currentSection: String? = null
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "cloud-backup", "device-transfer" -> currentSection = parser.name

                        "include" -> {
                            val domain = parser.getAttributeValue(null, "domain").orEmpty()
                            val path = parser.getAttributeValue(null, "path").orEmpty()
                            when (currentSection) {
                                "cloud-backup" -> cloudIncludes += domain to path
                                "device-transfer" -> transferIncludes += domain to path
                            }
                        }

                        "exclude" -> {
                            val domain = parser.getAttributeValue(null, "domain").orEmpty()
                            val path = parser.getAttributeValue(null, "path").orEmpty()
                            when (currentSection) {
                                "cloud-backup" -> cloudExcludes += domain to path
                                "device-transfer" -> transferExcludes += domain to path
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    if (parser.name == "cloud-backup" || parser.name == "device-transfer") {
                        currentSection = null
                    }
                }
            }
            eventType = parser.next()
        }

        assertThat(cloudIncludes).isEmpty()
        assertThat(transferIncludes).isEmpty()
        requiredExcludedDomains.forEach { domain ->
            assertThat(cloudExcludes).contains(domain to ".")
            assertThat(transferExcludes).contains(domain to ".")
        }

        val fullBackupParser = app.resources.getXml(R.xml.backup_rules)
        val fullIncludes = mutableListOf<Pair<String, String>>()
        val fullExcludes = mutableListOf<Pair<String, String>>()
        var fullEvent = fullBackupParser.eventType
        while (fullEvent != XmlPullParser.END_DOCUMENT) {
            if (fullEvent == XmlPullParser.START_TAG) {
                val domain = fullBackupParser.getAttributeValue(null, "domain").orEmpty()
                val path = fullBackupParser.getAttributeValue(null, "path").orEmpty()
                when (fullBackupParser.name) {
                    "include" -> fullIncludes += domain to path
                    "exclude" -> fullExcludes += domain to path
                }
            }
            fullEvent = fullBackupParser.next()
        }

        assertThat(fullIncludes).isEmpty()
        requiredExcludedDomains.forEach { domain ->
            assertThat(fullExcludes).contains(domain to ".")
        }
    }
}
