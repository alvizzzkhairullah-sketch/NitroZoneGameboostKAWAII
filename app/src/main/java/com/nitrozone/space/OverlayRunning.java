package com.nitrozone.space;

/** Simple flag: set true by the service once started, so the settings screen can refresh it live. */
final class OverlayRunning { static volatile boolean on = false; }
