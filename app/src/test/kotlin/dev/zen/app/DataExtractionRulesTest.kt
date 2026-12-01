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
    @Test
    fun manifest_enablesAllowBackup_andDataExtractionRulesExcludeTransientSessionFiles() {
        val app = ApplicationProvider.getApplicationContext<ZenApplication>()
        assertThat(app.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
            .isNotEqualTo(0)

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

        // The whole directory: Room's write-ahead log (zen.db-wal, zen.db-shm) holds recent writes.
        assertThat(cloudIncludes).contains("database" to ".")
        assertThat(cloudIncludes).contains("file" to "datastore")
        assertThat(cloudExcludes).contains("file" to "datastore/active_session.preferences_pb")
        assertThat(cloudExcludes).contains("file" to "datastore/active_liminal.preferences_pb")

        assertThat(transferIncludes).contains("database" to ".")
        assertThat(transferIncludes).contains("file" to "datastore")
        assertThat(transferExcludes).contains("file" to "datastore/active_session.preferences_pb")
        assertThat(transferExcludes).contains("file" to "datastore/active_liminal.preferences_pb")
    }
}
