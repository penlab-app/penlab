package dev.penlab.sdk;

/**
 * What PenLab offers any plugin app that wants to show an ongoing state (a recording, a long sync) as a chip in PenLab's
 * top bar. The plugin binds PenLab's exported service dev.penlab.app/.plugins.host.PluginStatusService, usually through
 * PenLabStatusClient. An older PenLab has no such service: the bind fails and nothing is shown.
 *
 * The status is JSON (PluginStatus) so both sides can read and test it without Android. Both calls are oneway: they never
 * block the plugin, and nothing is returned. PenLab shows a status only while the plugin is switched on, and clears it by
 * itself when the process that owns [owner] dies.
 */
interface IPenLabStatusHost {
  /** The status interface version (1). */
  int apiVersion();

  /**
   * Shows (or replaces) [pluginId]'s status. [statusJson] is a PluginStatus; a malformed one is ignored. [owner] is any
   * binder object of the plugin's process, the same one on every call: PenLab watches it and clears the chip when it dies.
   */
  oneway void setStatus(String pluginId, String statusJson, IBinder owner);

  /** Removes [pluginId]'s status. */
  oneway void clearStatus(String pluginId, IBinder owner);
}
