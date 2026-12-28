package com.mozkhan.shop

import android.net.Uri
import com.mozkhan.shop.voice.Endpoint
import com.mozkhan.shop.voice.Transcript
import com.mozkhan.shop.voice.VoiceEngine
import com.mozkhan.shop.voice.VoiceParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceEngineTest {
    private val ctx get() = RuntimeEnvironment.getApplication()

    @Test fun eventsBecomeText() {
        val t = Transcript()
        assertFalse(t.apply("""[{"type":"partial","open":[{"text":"دو"}],"tail":[{"text":"بهم"}]}]"""))
        assertEquals("دو بهم", t.text)
        assertEquals("", t.committed)
        assertTrue(t.apply("""[{"type":"commit","words":[{"text":"دو"},{"text":"بهمن."}]},{"type":"eou","at":1.2,"p":0.9}]"""))
        assertEquals("دو بهمن.", t.text)
        assertFalse(t.apply("""[{"type":"partial","open":[{"text":"و..."}],"tail":[]},{"type":"eou","p":0.2}]"""))
        assertEquals("دو بهمن. و", t.text)
        t.apply("""[{"type":"replace","words":[{"text":"سه"},{"text":"کنت"}]}]""")
        assertEquals("سه کنت", t.text)
        assertFalse(t.apply(""))
    }

    @Test fun aCommandEndsWhenTheWordsStandStill() {
        val e = Endpoint()
        assertFalse(e.over("", false, 1_000))
        assertFalse(e.over("دو", false, 2_000))
        assertFalse(e.over("دو بهمن", false, 3_000))
        assertFalse(e.over("دو بهمن.", false, 4_700)) // only punctuation changed
        assertTrue(e.over("دو بهمن.", false, 4_800))
        assertTrue(Endpoint().over("دو بهمن", true, 500)) // the engine's own mark still ends it at once
        assertTrue(Endpoint().over("", false, 8_000)) // nobody spoke
    }

    /** the engine writes punctuation; the command parser must not mind */
    @Test fun punctuationDoesNotReachTheParser() {
        assertEquals("2 تا بهمن و یک وینستون", VoiceParser.norm("۲ تا بهمن، و یک وینستون."))
    }

    @Test fun modelIsInstalledFromThePackedOrPlainFileAndAnythingElseIsRefused() = runBlocking {
        val body = "TZF2 model".toByteArray()
        val gz = File(ctx.cacheDir, "fa.tzf.gz").apply { GZIPOutputStream(outputStream()).use { it.write(body) } }
        assertTrue(VoiceEngine.importModel(ctx, Uri.fromFile(gz)).isSuccess)
        assertTrue(VoiceEngine.installed(ctx))
        val plain = File(ctx.cacheDir, "fa.tzf").apply { writeBytes(body) }
        assertTrue(VoiceEngine.importModel(ctx, Uri.fromFile(plain)).isSuccess)
        val wrong = File(ctx.cacheDir, "x.zip").apply { writeBytes("PK nothing".toByteArray()) }
        assertTrue(VoiceEngine.importModel(ctx, Uri.fromFile(wrong)).isFailure)
        assertTrue(VoiceEngine.installed(ctx)) // the good one stays
        VoiceEngine.delete(ctx)
        assertFalse(VoiceEngine.installed(ctx))
    }
}
