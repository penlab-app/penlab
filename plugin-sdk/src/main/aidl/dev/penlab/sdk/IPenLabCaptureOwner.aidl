package dev.penlab.sdk;

/**
 * What a page capture's owner token may be, so that PenLab can say when it ends the capture by itself. PenLabPageCaptureClient
 * sends one. A plain Binder is still a good token: a call it does not know is ignored.
 */
oneway interface IPenLabCaptureOwner {
  /** PenLab no longer draws into the Surface; [code] is the reason, one of PenLabBridge's PAGE_CAPTURE_* codes. */
  void ended(int code);
}
