package voltum.config;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public class VoltumConfigScreen extends Screen {

    private static final String KEY = "voltum.config.";
    private static final int WIDTH = 200;
    private static final int SPACING = 4;
    private static final int[] DISTANCES = {8, 12, 16, 20, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128};
    private static final String[] OPTIONS = {"headsEnabled", "headAtlas", "headBatching", "headSkinCache", "headBake", "headDistanceCulling", "headDistance", "headOcclusion",
            "signsEnabled", "signBake", "signDistanceCulling", "signDistance", "signOcclusion",
            "bannersEnabled", "bannerBake", "bannerWave", "bannerDistanceCulling", "bannerDistance", "bannerOcclusion",
            "entitiesEnabled", "entityBatching", "standBake", "cushionBake", "blockDisplayBake", "textDisplayBake", "entityOcclusion", "particleOcclusion"};
    private static final String[] PAGES = {"heads", "signs", "banners", "entities"};

    private final Screen parent;
    private final ConfigValues values;
    private Button apply;
    private HeaderAndFooterLayout layout;
    private int page;

    public VoltumConfigScreen(Screen parent) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
        this.values = ConfigValues.load();
    }

    @Override
    protected void init() {
        layout = new HeaderAndFooterLayout(this);
        layout.addTitleHeader(title, font);

        GridLayout grid = new GridLayout().spacing(SPACING);
        GridLayout.RowHelper rows = grid.createRowHelper(2);
        LinearLayout tabs = LinearLayout.horizontal().spacing(SPACING);
        int tabWidth = (WIDTH * 2 + SPACING - SPACING * (PAGES.length - 1)) / PAGES.length;
        for (int i = 0; i < PAGES.length; i++) {
            int target = i;
            Button tab = Button.builder(Component.translatable(KEY + "page." + PAGES[i]), b -> {
                page = target;
                rebuildWidgets();
            }).width(tabWidth).build();
            tab.active = i != page;
            tabs.addChild(tab);
        }
        rows.addChild(tabs, 2);
        if (page == 0) {
            boolean on = values.bool("headsEnabled");
            rows.addChild(toggle("headsEnabled", WIDTH * 2 + SPACING), 2);
            rows.addChild(activeIf(toggle("headDistanceCulling", WIDTH), on));
            rows.addChild(activeIf(new StepSlider("headDistance", DISTANCES), on && values.bool("headDistanceCulling")));
            rows.addChild(activeIf(toggle("headOcclusion", WIDTH), on));
            rows.addChild(activeIf(toggle("headAtlas", WIDTH), on));
            rows.addChild(activeIf(toggle("headBake", WIDTH), on));
            rows.addChild(activeIf(toggle("headBatching", WIDTH), on && values.bool("headAtlas")));
            rows.addChild(activeIf(toggle("headSkinCache", WIDTH), on), 2);
        } else if (page == 1) {
            boolean on = values.bool("signsEnabled");
            rows.addChild(toggle("signsEnabled", WIDTH * 2 + SPACING), 2);
            rows.addChild(activeIf(toggle("signDistanceCulling", WIDTH), on));
            rows.addChild(activeIf(new StepSlider("signDistance", DISTANCES), on && values.bool("signDistanceCulling")));
            rows.addChild(activeIf(toggle("signOcclusion", WIDTH), on));
            rows.addChild(activeIf(toggle("signBake", WIDTH), on));
        } else if (page == 2) {
            boolean on = values.bool("bannersEnabled");
            rows.addChild(toggle("bannersEnabled", WIDTH * 2 + SPACING), 2);
            rows.addChild(activeIf(toggle("bannerDistanceCulling", WIDTH), on));
            rows.addChild(activeIf(new StepSlider("bannerDistance", DISTANCES), on && values.bool("bannerDistanceCulling")));
            rows.addChild(activeIf(toggle("bannerOcclusion", WIDTH), on));
            rows.addChild(activeIf(toggle("bannerBake", WIDTH), on));
            rows.addChild(activeIf(toggle("bannerWave", WIDTH), on && values.bool("bannerBake")), 2);
        } else {
            boolean on = values.bool("entitiesEnabled");
            rows.addChild(toggle("entitiesEnabled", WIDTH * 2 + SPACING), 2);
            rows.addChild(activeIf(toggle("standBake", WIDTH), on));
            //#if MC >= 26.3
            rows.addChild(activeIf(toggle("cushionBake", WIDTH), on));
            //#endif
            rows.addChild(activeIf(toggle("blockDisplayBake", WIDTH), on));
            rows.addChild(activeIf(toggle("textDisplayBake", WIDTH), on));
            rows.addChild(activeIf(toggle("entityOcclusion", WIDTH), on && (values.bool("standBake") || values.bool("cushionBake") || values.bool("blockDisplayBake")
                    || values.bool("textDisplayBake"))));
            rows.addChild(activeIf(toggle("particleOcclusion", WIDTH), on));
            rows.addChild(activeIf(toggle("entityBatching", WIDTH), on));
        }
        rows.addChild(button(Component.translatable(KEY + "resetAll"), KEY + "resetAll.tooltip", () -> {
            values.reset(OPTIONS);
            rebuildWidgets();
        }), 2);
        layout.addToContents(grid);

        LinearLayout footer = LinearLayout.horizontal().spacing(8);
        footer.addChild(Button.builder(CommonComponents.GUI_CANCEL, button -> close()).width(120).build());
        apply = footer.addChild(Button.builder(Component.translatable(KEY + "apply"), button -> {
            values.apply();
            button.active = false;
        }).width(120).build());
        apply.active = values.changed();
        footer.addChild(Button.builder(CommonComponents.GUI_DONE, button -> {
            values.apply();
            close();
        }).width(120).build());
        layout.addToFooter(footer);

        layout.visitWidgets(this::addRenderableWidget);
        repositionElements();
    }

    @Override
    public void tick() {
        super.tick();
        if (apply != null) {
            apply.active = values.changed();
        }
    }

    @Override
    protected void repositionElements() {
        layout.arrangeElements();
    }

    @Override
    public void onClose() {
        values.apply();
        close();
    }

    private void close() {
        //#if MC >= 26.2
        minecraft.gui.setScreen(parent);
        //#else
        minecraft.setScreen(parent);
        //#endif
    }

    private Button button(Component message, String tooltip, Runnable action) {
        return Button.builder(message, button -> action.run()).width(WIDTH * 2 + SPACING).tooltip(Tooltip.create(Component.translatable(tooltip))).build();
    }

    private Button toggle(String option, int width) {
        Button button = Button.builder(toggleMessage(option), b -> {
            values.set(option, !values.bool(option));
            rebuildWidgets();
        }).width(width).build();
        button.setTooltip(Tooltip.create(Component.translatable(KEY + option + ".tooltip")));
        return button;
    }

    private Component toggleMessage(String option) {
        boolean on = values.bool(option);
        Component value = Component.translatable(KEY + (on ? "yes" : "no")).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED);
        return named(option, value);
    }

    private static <T extends AbstractWidget> T activeIf(T widget, boolean active) {
        widget.active = widget.active && active;
        return widget;
    }

    private static MutableComponent named(String option, Component value) {
        return Component.translatable(KEY + "value", Component.translatable(KEY + option), value);
    }

    private static int nearest(int[] steps, int value) {
        int best = 0;
        for (int i = 1; i < steps.length; i++) {
            if (Math.abs(steps[i] - value) < Math.abs(steps[best] - value)) {
                best = i;
            }
        }
        return best;
    }

    private final class StepSlider extends AbstractSliderButton {

        private final String option;
        private final int[] steps;

        StepSlider(String option, int[] steps) {
            super(0, 0, WIDTH, 20, Component.empty(), nearest(steps, values.integer(option)) / (double) (steps.length - 1));
            this.option = option;
            this.steps = steps;
            setTooltip(Tooltip.create(Component.translatable(KEY + option + ".tooltip")));
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(named(option, Component.translatable(KEY + "unit.blocks", values.integer(option))));
        }

        @Override
        protected void applyValue() {
            values.set(option, steps[(int) Math.round(value * (steps.length - 1))]);
        }
    }
}
