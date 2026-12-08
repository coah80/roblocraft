package com.roblocraft.client.place;

import com.roblocraft.client.ui.UiButton;
import com.roblocraft.client.ui.UiConfig;
import com.roblocraft.client.ui.UiDraw;
import com.roblocraft.client.ui.UiEditBox;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import java.nio.file.Path;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class RobloxImportScreen extends ImportPlaceScreen {
    private UiEditBox nameBox;
    private boolean renderingUi;

    public RobloxImportScreen(Screen parent, Path file) {
        super(parent, file);
    }

    private double px(double x) {
        return x * this.minecraft.getWindow().getGuiScale() / UiConfig.scale();
    }

    private double py(double y) {
        return y * this.minecraft.getWindow().getGuiScale() / UiConfig.scale();
    }

    private static int cx() {
        return UiDraw.width() / 2;
    }

    private static int top() {
        return UiDraw.height() / 2 - 72;
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(new UiButton("Back", cx() - 130, top() + 104, 125, 28, true, UiButton.Style.MENU, b -> onClose()));
        if (!ready()) {
            return;
        }
        this.nameBox = new UiEditBox(this.font, cx() - 130, top() + 62, 260, 26, Component.literal("World name")).roblox();
        this.nameBox.setMaxLength(64);
        this.nameBox.setValue(defaultName());
        addRenderableWidget(this.nameBox);
        UiButton create = new UiButton(creating() ? "Creating…" : "Create", cx() + 5, top() + 104, 125, 28, true,
                UiButton.Style.MENU, b -> createWorld(this.nameBox == null ? "" : this.nameBox.getValue()));
        create.active = !creating();
        addRenderableWidget(create);
    }

    @Override
    protected void setInitialFocus() {
        if (this.nameBox != null) {
            setInitialFocus(this.nameBox);
        }
    }

    @Override
    protected void draw(GuiGraphics g, int mx, int my, float partial) {
        UiDraw.fill(g, cx() - 160, top(), cx() + 160, top() + 144, 0xee333333);
        UiDraw.fill(g, cx() - 160, top(), cx() + 160, top() + 2, 0xffaaaaaa);
        UiDraw.text(g, "Import Roblox place", cx() - 140, top() + 10, 280, 18, 16, 0xffffffff, true, XAlign.CENTER, YAlign.CENTER);
        UiDraw.text(g, this.fileName, cx() - 140, top() + 30, 280, 14, 12, UiDraw.MUTED, false, XAlign.CENTER, YAlign.CENTER);
        if (error() != null) {
            UiDraw.wrapped(g, error(), cx() - 140, top() + 50, 280, 48, 12, 0xffff6b6b, false, XAlign.CENTER, YAlign.TOP);
        } else if (!ready()) {
            UiDraw.text(g, "Reading file…", cx() - 140, top() + 50, 280, 48, 12, UiDraw.MUTED, false, XAlign.CENTER, YAlign.TOP);
        } else {
            UiDraw.text(g, "World name", cx() - 130, top() + 50, 260, 12, 12, UiDraw.MUTED, false, XAlign.LEFT, YAlign.CENTER);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g, mx, my, partial);
        UiDraw.begin(g);
        renderingUi = true;
        try {
            draw(g, (int) px(mx), (int) py(my), partial);
            super.render(g, (int) px(mx), (int) py(my), partial);
        } finally {
            renderingUi = false;
            UiDraw.end(g);
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int x, int y, float partial) {
        if (renderingUi) return;
        if (this.minecraft.level == null) renderPanorama(g, partial);
        g.fill(0, 0, this.width, this.height, 0x66000000);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return super.mouseClicked(px(x), py(y), button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return super.mouseReleased(px(x), py(y), button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return super.mouseDragged(px(x), py(y), button, px(dx), py(dy));
    }
}
