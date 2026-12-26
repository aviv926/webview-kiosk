package uk.nktnet.webviewkiosk.utils.webview

import android.util.Log
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MutualTlsDiagnosticCaptureTest {
    private val context = RuntimeEnvironment.getApplication()
    private val file = MutualTlsDiagnosticCapture.file(context)

    @Before
    fun clearPreviousCapture() {
        MutualTlsDiagnosticCapture.finish(context)
        file.delete()
    }

    @After
    fun stopCapture() {
        MutualTlsDiagnosticCapture.finish(context)
        file.delete()
    }

    @Test
    fun forceStopCapturePersistsThreadtimeLinesAndStopsAfterExport() {
        MutualTlsDiagnosticCapture.start(
            context,
            MutualTlsCapturePhase.ForceStop,
        )
        MutualTlsDiagnosticCapture.log(
            context,
            Log.INFO,
            "MutualTls",
            "request=1 start",
        )

        assertEquals(
            "mtls-force-stop.txt",
            MutualTlsDiagnosticCapture.exportFileName(context),
        )
        val captured = file.readText()
        assertTrue(captured.startsWith("Capture started: mtls-force-stop.txt\n"))
        assertTrue(
            Regex("""\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3} \d+ \d+ I MutualTls: request=1 start""")
                .containsMatchIn(captured),
        )

        MutualTlsDiagnosticCapture.finish(context)
        MutualTlsDiagnosticCapture.log(
            context,
            Log.INFO,
            "MutualTls",
            "ignored after export",
        )

        assertFalse(file.readText().contains("ignored after export"))
    }

    @Test
    fun rebootCaptureReplacesPreviousPhaseAndUsesRequestedExportName() {
        MutualTlsDiagnosticCapture.start(
            context,
            MutualTlsCapturePhase.ForceStop,
        )
        MutualTlsDiagnosticCapture.log(
            context,
            Log.INFO,
            "MutualTls",
            "force-stop event",
        )

        MutualTlsDiagnosticCapture.start(context, MutualTlsCapturePhase.Reboot)
        MutualTlsDiagnosticCapture.log(
            context,
            Log.ERROR,
            "MutualTlsAliasRepo",
            "storage unavailable",
        )

        assertEquals(
            "mtls-reboot.txt",
            MutualTlsDiagnosticCapture.exportFileName(context),
        )
        val captured = file.readText()
        assertFalse(captured.contains("force-stop event"))
        assertTrue(captured.startsWith("Capture started: mtls-reboot.txt\n"))
        assertTrue(captured.contains(" E MutualTlsAliasRepo: storage unavailable"))
    }
}
