package dev.penlab.sdk;

import android.os.Bundle;

/**
 * Page capture: PenLab draws only the page (paper, ruling, PDF, pictures, ink, the line being written, the laser) into a
 * Surface a plugin hands over, for example a screen recorder's video encoder input. Nothing else of the screen (toolbars,
 * other apps, notifications) reaches the Surface. The plugin binds PenLab's exported service
 * dev.penlab.app/.plugins.host.PageCaptureService, usually through PenLabPageCaptureClient. An older PenLab has no such
 * service: the bind fails.
 *
 * Page pixels are private, so PenLab only draws for a plugin app that is installed, switched on in PenLab and declares a
 * "pageCapture" capability in its manifest, with the plugin id it sends. One capture at a time.
 */
interface IPenLabPageCapture {
  /** The page capture interface version (1). */
  int apiVersion();

  /**
   * Whether start() would be allowed for [pluginId] right now, without drawing anything: one of PenLabBridge's
   * PAGE_CAPTURE_* codes. A plugin calls it before it commits to page capture (for example before it skips Android's
   * screen-capture dialog), so it can still fall back while its activity is visible.
   */
  int check(String pluginId);

  /**
   * Starts drawing the page into the Surface in [args] (PenLabBridge.PAGE_CAPTURE_SURFACE, with PAGE_CAPTURE_WIDTH and
   * PAGE_CAPTURE_HEIGHT, its buffer size in pixels). Returns PenLabBridge.PAGE_CAPTURE_OK or the reason it refused.
   * [owner] is any binder object of the plugin's process: PenLab stops by itself and lets go of the Surface when that
   * process dies. A second start from the same app replaces its capture.
   */
  int start(String pluginId, in Bundle args, IBinder owner);

  /** Stops drawing and lets go of the Surface. Returns once PenLab no longer draws into it. */
  void stop(String pluginId, IBinder owner);
}
