package dev.zen.feature.liminal.data

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VoiceMemoStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val dir: File by lazy { File(tmp.root, VoiceMemoStore.DIR) }
    private val store by lazy { VoiceMemoStore(dir) }

    @Test
    fun newNames_areStableAndResolveInsideTheFolder() {
        val name = store.newName(nightStartedWall = 1_700L, nowWall = 1_900L)

        assertThat(name).isEqualTo("night_1700_1900.m4a")
        assertThat(store.fileFor(name)).isEqualTo(File(dir, name))
        assertThat(dir.isDirectory).isTrue()
    }

    @Test
    fun sameMillisecondDoesNotReuseAnExistingRecording() {
        val first = store.newName(1, 2)
        store.fileFor(first)!!.writeText("original")
        assertThat(store.newName(1, 2)).isNotEqualTo(first)
        assertThat(store.fileFor(first)!!.readText()).isEqualTo("original")
    }

    @Test
    fun foreignNames_areRefused() = runTest {
        File(tmp.root, "zen.db").writeText("db")

        assertThat(store.fileFor("../zen.db")).isNull()
        assertThat(store.fileFor("night_1_2.mp3")).isNull()
        assertThat(store.exists("../zen.db")).isFalse()
        assertThat(store.delete("../zen.db")).isFalse()
        assertThat(File(tmp.root, "zen.db").exists()).isTrue()
    }

    @Test
    fun deleteOrphans_keepsOnlyLinkedMemos() = runTest {
        listOf("night_1_2.m4a", "night_1_3.m4a", "night_4_5.m4a").forEach { store.fileFor(it)?.writeText("aac") }

        assertThat(store.deleteOrphans(keep = setOf("night_1_3.m4a"))).isEqualTo(2)

        assertThat(dir.list()?.toList()).containsExactly("night_1_3.m4a")
        assertThat(store.delete("night_1_3.m4a")).isTrue()
        assertThat(store.exists("night_1_3.m4a")).isFalse()
    }

    @Test
    fun deleteOrphans_withoutAFolder_isANoOp() = runTest {
        assertThat(store.deleteOrphans(emptySet())).isEqualTo(0)
    }
}
