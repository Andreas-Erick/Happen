package com.happen.app

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.happen.app.data.BlsFoods
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BlsFoodsTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext

    /** A phone that goes off right after the first start can leave the unpacked file empty. */
    @Test fun anEmptyFoodTableIsUnpackedAgain() {
        val dir = File(app.cacheDir, "bls-test").apply { mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            File(dir, "bls-4.0.db").writeBytes(ByteArray(0))
            val foods = BlsFoods(object : ContextWrapper(app) { override fun getNoBackupFilesDir() = dir }, scope)
            runBlocking { assertEquals(138, foods.nutrients().size); assertEquals(7140, foods.names().size) }
        } finally {
            scope.cancel(); dir.deleteRecursively()
        }
    }
}
