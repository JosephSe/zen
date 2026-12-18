package dev.zen.app

import com.google.common.truth.Truth.assertThat
import dev.zen.app.ui.settings.archiveFileName
import dev.zen.app.ui.settings.archiveSchema
import org.junit.Test

class CapsuleArchiveTest {
    @Test
    fun manifestAndNamesRejectUnsafeInput() {
        assertThat(archiveSchema("""{"schema":14}""")).isEqualTo(14)
        assertThat(archiveSchema("nope")).isNull()
        assertThat(archiveFileName("memos/night_1_2.m4a")).isEqualTo("night_1_2.m4a")
        assertThat(archiveFileName("../zen.db")).isEqualTo("zen.db")
        assertThat(archiveFileName("memos/a b.m4a")).isNull()
    }
}
