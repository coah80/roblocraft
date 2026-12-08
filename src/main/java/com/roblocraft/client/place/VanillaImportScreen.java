package com.roblocraft.client.place;

import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public class VanillaImportScreen extends ImportPlaceScreen {
    private EditBox nameBox;

    public VanillaImportScreen(Screen parent, Path file) {
        super(parent, file);
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose())
                .bounds(this.width / 2 - 102, this.height - 28, 100, 20).build());
        if (!ready()) {
            return;
        }
        this.nameBox = new EditBox(this.font, this.width / 2 - 100, 96, 200, 20, Component.literal("World name"));
        this.nameBox.setMaxLength(64);
        this.nameBox.setValue(defaultName());
        addRenderableWidget(this.nameBox);
        Button create = Button.builder(Component.literal(creating() ? "Creating…" : "Create"),
                b -> createWorld(this.nameBox == null ? "" : this.nameBox.getValue()))
                .bounds(this.width / 2 + 2, this.height - 28, 100, 20).build();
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
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        g.drawCenteredString(this.font, this.title, this.width / 2, 20, 0xFFFFFF);
        g.drawCenteredString(this.font, "Importing " + this.fileName, this.width / 2, 50, 0xA0A0A0);
        if (error() != null) {
            List<FormattedCharSequence> lines = this.font.split(Component.literal(error()), Math.max(100, this.width - 80));
            int y = 70;
            for (FormattedCharSequence line : lines) {
                g.drawCenteredString(this.font, line, this.width / 2, y, 0xFF6B6B);
                y += 10;
            }
        } else if (!ready()) {
            g.drawCenteredString(this.font, "Reading file…", this.width / 2, 70, 0xA0A0A0);
        } else {
            g.drawCenteredString(this.font, "World name", this.width / 2, 84, 0xA0A0A0);
        }
    }
}
