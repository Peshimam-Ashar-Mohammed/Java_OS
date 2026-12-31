package org.javaos.kernel.gui;

import org.javaos.kernel.io.Serial;

/** Boots the reusable framebuffer layer and paints the desktop plus the real J-Shell terminal surface. */
public final class DesktopGraphics {
    private DesktopGraphics() { }

    public static int initAndRender() {
        if (Framebuffer.init() == 0) {
            Serial.println("[GFX] framebuffer unavailable or unsupported");
            return 0;
        }
        Framebuffer.clear(ZenTheme.BACKGROUND);
        Framebuffer.fillRect(0, 0, Framebuffer.width(), 42, ZenTheme.SURFACE);
        Framebuffer.fillRect(0, 40, Framebuffer.width(), 2, ZenTheme.DEEP);
        Framebuffer.fillRect(16, 12, 18, 18, ZenTheme.PRIMARY);
        Framebuffer.fillRect(20, 16, 10, 10, ZenTheme.SURFACE);
        BitmapFont.drawText("ZENJAVAOS", 44, 16, 2, ZenTheme.WHITE);
        int right = Framebuffer.width() - 144;
        BitmapFont.drawText("J-CORE  READY", right, 18, 1, ZenTheme.MUTED);

        int terminal = GraphicalTerminal.init();
        Serial.print("[GFX] desktop rendered ");
        Serial.printInt(Framebuffer.width());
        Serial.print("x");
        Serial.printInt(Framebuffer.height());
        if (terminal != 0) Serial.println(" RGB32 terminal=ready");
        else Serial.println(" RGB32 terminal=unavailable");
        return terminal;
    }
}
