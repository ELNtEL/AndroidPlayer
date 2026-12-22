package com.wondle.player

import java.io.File
import java.util.UUID

/** Lets tests on a PC use the real C++ equalizer. */
object DesktopEq {
    private val loaded by lazy {
        val library = File(System.getProperty("player.eq.desktop")!!)
        check(library.exists()) { "Run dsp-tests/build.sh first" }
        // Java loads a given library file only once per process, and Robolectric can need it several times.
        val folder = File("build/tmp/eq-native").apply { mkdirs() }
        folder.listFiles()?.forEach { it.delete() } // Copies still in use can't be deleted, which is fine.
        val copy = library.copyTo(File(folder, "${UUID.randomUUID()}.dll"))
        System.setProperty("player.eq.library", copy.absolutePath)
        com.wondle.player.eq.NativeEq
    }

    fun load() {
        loaded
    }
}
