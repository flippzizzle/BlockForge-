package com.example

import android.app.Application
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.model.StudioLoadState
import com.example.viewmodel.StudioEvent
import com.example.viewmodel.StudioViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudioViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun `blockforge html asset contains required CDNs and starter blocks`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = StudioViewModel(app)
    val html = vm.loadStudioHtml()

    assertTrue(html.contains("blockly.min.js"))
    assertTrue(html.contains("jszip.min.js"))
    assertTrue(html.contains("https://accounts.google.com/gsi/client"))
    assertTrue(html.contains("https://www.googleapis.com/auth/drive.file"))
    assertTrue(html.contains("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart"))
    assertTrue(html.contains("Hello World Counter"))
    assertTrue(html.contains("html_page_container"))
    assertTrue(html.contains("html_canvas"))
    assertTrue(html.contains("css_flex_center"))
    assertTrue(html.contains("js_on_click"))
    assertTrue(html.contains("game_loop"))
    assertTrue(html.contains("canvas_draw_rect"))
    assertTrue(html.contains("sprite_create"))
    assertTrue(html.contains("sprite_collides"))
    assertTrue(html.contains("game_play_tone"))
    assertTrue(html.contains("getCoinCatcherTemplate"))
    assertTrue(html.contains("getPaddleBounceTemplate"))
  }

  @Test
  fun `state transitions and base64 export work correctly`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = StudioViewModel(app)

    assertTrue(vm.uiState.value.loadState is StudioLoadState.Loading)

    vm.onStudioReady()
    assertTrue(vm.uiState.value.loadState is StudioLoadState.Ready)

    vm.onProjectUpdated("  Portfolio Site  ")
    assertEquals("Portfolio Site", vm.uiState.value.projectName)

    vm.onStudioError("Offline")
    assertTrue(vm.uiState.value.loadState is StudioLoadState.Error)

    val raw = "<h1>Test</h1>"
    val encoded = Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    vm.enqueueBase64Export("test.html", "text/html", encoded)

    val event = withTimeout(5_000) { vm.events.first() }
    assertTrue(event is StudioEvent.RequestSaveDocument)
    val saveEvent = event as StudioEvent.RequestSaveDocument
    assertEquals("test.html", saveEvent.export.filename)
    assertEquals("text/html", saveEvent.export.mimeType)
    assertEquals(raw, saveEvent.export.bytes.toString(Charsets.UTF_8))
  }
}
