package com.joymusic.desktop.window.jna

import com.joymusic.desktop.window.jna.structure.WinUserConst.HTCLIENT
import com.joymusic.desktop.window.jna.structure.WinUserConst.HTCLOSE
import com.joymusic.desktop.window.jna.structure.WinUserConst.HTMAXBUTTON
import com.joymusic.desktop.window.jna.structure.WinUserConst.HTMINBUTTON
import com.joymusic.desktop.window.jna.structure.WinUserConst.HTTRANSPANRENT
import com.joymusic.desktop.window.jna.structure.WinUserConst.WM_LBUTTONDOWN
import com.joymusic.desktop.window.jna.structure.WinUserConst.WM_LBUTTONUP
import com.joymusic.desktop.window.jna.structure.WinUserConst.WM_MOUSEMOVE
import com.joymusic.desktop.window.jna.structure.WinUserConst.WM_NCHITTEST
import com.joymusic.desktop.window.jna.structure.WinUserConst.WM_NCLBUTTONDOWN
import com.joymusic.desktop.window.jna.structure.WinUserConst.WM_NCLBUTTONUP
import com.joymusic.desktop.window.jna.structure.WinUserConst.WM_NCMOUSEMOVE
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.BaseTSD
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.LRESULT
import com.sun.jna.platform.win32.WinDef.POINT
import com.sun.jna.platform.win32.WinUser
import org.jetbrains.skiko.SkiaLayer
import java.util.Collections
import java.util.IdentityHashMap

class SkiaLayerWindowProcedure(
    skiaLayer: SkiaLayer,
    private val hitTest: (x: Float, y: Float) -> Int,
) : WindowProcedure {
    private companion object {
        val activeProcedures: MutableSet<SkiaLayerWindowProcedure> =
            Collections.synchronizedSet(Collections.newSetFromMap(IdentityHashMap()))
    }

    private val windowHandle = HWND(Pointer(skiaLayer.windowHandle))
    internal val contentHandle = HWND(skiaLayer.canvas.let(Native::getComponentPointer))
    private val defaultWindowProcedure =
        User32Extend.instance?.setWindowLong(contentHandle, WinUser.GWL_WNDPROC, this) ?: BaseTSD.LONG_PTR(-1)

    @Volatile
    private var detached = false
    private val reusablePoint = POINT()
    private var hitResult = 1

    init {
        activeProcedures.add(this)
    }

    fun detach() {
        if (detached) return
        detached = true
        if (Pointer.nativeValue(defaultWindowProcedure.toPointer()) != -1L) {
            runCatching {
                User32Extend.instance?.SetWindowLongPtr(contentHandle, WinUser.GWL_WNDPROC, defaultWindowProcedure.toPointer())
            }
        }
        activeProcedures.remove(this)
    }

    override fun callback(
        hwnd: HWND,
        uMsg: Int,
        wParam: WinDef.WPARAM,
        lParam: WinDef.LPARAM,
    ): LRESULT =
        try {
            if (detached) {
                User32Extend.instance?.CallWindowProc(defaultWindowProcedure, hwnd, uMsg, wParam, lParam) ?: LRESULT(0)
            } else {
                when (uMsg) {
                    WM_NCHITTEST -> {
                        hitResult = lParam.useMousePoint { x, y -> hitTest(x.toFloat(), y.toFloat()) }
                        when (hitResult) {
                            HTCLIENT, HTMAXBUTTON, HTMINBUTTON, HTCLOSE -> LRESULT(hitResult.toLong())
                            else -> LRESULT(HTTRANSPANRENT.toLong())
                        }
                    }

                    WM_NCMOUSEMOVE -> {
                        User32Extend.instance?.SendMessage(contentHandle, WM_MOUSEMOVE, wParam, lParam)
                        LRESULT(0)
                    }

                    WM_NCLBUTTONDOWN -> {
                        User32Extend.instance?.SendMessage(contentHandle, WM_LBUTTONDOWN, wParam, lParam)
                        LRESULT(0)
                    }

                    WM_NCLBUTTONUP -> {
                        User32Extend.instance?.SendMessage(contentHandle, WM_LBUTTONUP, wParam, lParam)
                        LRESULT(0)
                    }

                    else -> {
                        User32Extend.instance?.CallWindowProc(defaultWindowProcedure, hwnd, uMsg, wParam, lParam) ?: LRESULT(0)
                    }
                }
            }
        } catch (_: Throwable) {
            runCatching {
                User32Extend.instance?.CallWindowProc(defaultWindowProcedure, hwnd, uMsg, wParam, lParam) ?: LRESULT(0)
            }.getOrDefault(LRESULT(0))
        }

    internal inline fun <T> WinDef.LPARAM.useMousePoint(crossinline block: (x: Int, y: Int) -> T): T {
        val lParamValue = toInt()
        reusablePoint.x = lParamValue.lowWord.toShort().toInt()
        reusablePoint.y = lParamValue.highWord.toShort().toInt()
        reusablePoint.write()
        User32Extend.instance?.ScreenToClient(windowHandle, reusablePoint)
        reusablePoint.read()
        return block(reusablePoint.x, reusablePoint.y)
    }
}
