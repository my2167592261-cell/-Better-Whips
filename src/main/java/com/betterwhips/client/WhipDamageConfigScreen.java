package com.betterwhips.client;

import com.betterwhips.config.WhipDamageConfig;
import com.betterwhips.config.WhipConfigSnapshot;
import com.betterwhips.network.WhipConfigNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class WhipDamageConfigScreen extends Screen {
    private static final int PANEL_WIDTH = 660;
    private static final int PANEL_HEIGHT = 368;
    private static final int SIDEBAR_WIDTH = 190;
    private static final int SIDEBAR_VISIBLE = 10;
    private static final int TEXT = 0xFFE9F0F7;
    private static final int MUTED = 0xFFA5B3C4;
    private static final int ACCENT = 0xFF6EC6ED;

    private enum Section { GENERAL, WHIPS, CROSSOVER }
    private record Weapon(String id, String nameKey, List<WhipDamageConfig.NumericEntry> entries) {}
    private record Field(WhipDamageConfig.NumericEntry entry, EditBox box, int labelY, String labelKey) {}

    private final Screen parent;
    private final Map<String, String> drafts = new LinkedHashMap<>();
    private final Map<String, Double> exact = new LinkedHashMap<>();
    private WhipConfigSnapshot baseline;
    private boolean globalScope, pending;
    private int waitingTicks;
    private long revision;
    private WhipConfigNetwork.State seen;
    private boolean hasServerState;
    private boolean initialQuery;
    private final List<Weapon> whips = new ArrayList<>();
    private final List<Weapon> crossover = new ArrayList<>();
    private final List<Field> fields = new ArrayList<>();
    private Section section = Section.WHIPS;
    private int relayPage;
    private int normalSelection;
    private int crossoverSelection;
    private int normalScroll;
    private int crossoverScroll;
    private boolean enchantableDraft;
    private boolean offhandDraft;
    private boolean mixedUseDraft;
    private boolean slowWhileUsingDraft;
    private boolean witherBreakBlocksDraft;
    private float uiScale = 1.0F;
    private int virtualWidth;
    private int virtualHeight;
    private int px;
    private int py;
    private Component status = Component.empty();
    private final ConfigBackgroundBlur backgroundBlur = new ConfigBackgroundBlur();

    public WhipDamageConfigScreen(Screen parent) {
        super(Component.translatable("config.better_whips.screen.title"));
        this.parent = parent;
        Map<String, List<WhipDamageConfig.NumericEntry>> grouped = new LinkedHashMap<>();
        for (WhipDamageConfig.NumericEntry entry : WhipDamageConfig.allEntries()) {
            String weaponId = entry.id().startsWith("royal_slime_whip") ? "royal_slime_whip" : entry.id();
            grouped.computeIfAbsent(weaponId, unused -> new ArrayList<>()).add(entry);
        }
        for (var entry : grouped.entrySet()) {
            String id = entry.getKey();
            Weapon weapon = new Weapon(id, "item.better_whips." + id, List.copyOf(entry.getValue()));
            (id.equals("dark_harvest") || id.equals("possession") || id.startsWith("castlevania_") ? crossover : whips).add(weapon);
        }
        globalScope = Minecraft.getInstance().getConnection() == null;
        seen=WhipConfigClient.state();
        if(!globalScope && seen!=null){revision=seen.revision();hasServerState=true;loadDraft(seen.values());}
        else loadDraft(WhipDamageConfig.globalSnapshot());
    }

    @Override
    protected void init() {
        fields.clear();
        if(!initialQuery && minecraft.getConnection()!=null){initialQuery=true;WhipConfigNetwork.query();}

        uiScale = Math.min(2.5F, Math.min((width - 18.0F) / PANEL_WIDTH,
                (height - 18.0F) / PANEL_HEIGHT));
        uiScale = Math.max(0.30F, uiScale);
        virtualWidth = Math.round(width / uiScale);
        virtualHeight = Math.round(height / uiScale);
        px = (virtualWidth - PANEL_WIDTH) / 2;
        py = (virtualHeight - PANEL_HEIGHT) / 2;
        boolean editable = canEdit();

        addButton("config.better_whips.screen.category.general", px + 15, py + 39, 204, 22,
                button -> switchSection(Section.GENERAL)).active = section != Section.GENERAL;
        addButton("config.better_whips.screen.category.whips", px + 227, py + 39, 204, 22,
                button -> switchSection(Section.WHIPS)).active = section != Section.WHIPS;
        addButton("config.better_whips.screen.category.crossover", px + 439, py + 39, 205, 22,
                button -> switchSection(Section.CROSSOVER)).active = section != Section.CROSSOVER;

        Button scope = addButton(globalScope ? "config.better_whips.screen.scope_global" : "config.better_whips.screen.scope_world",
                px+270,py+10,150,22, b -> switchScope());
        scope.active = minecraft.hasSingleplayerServer() && !pending;
        addButton("config.better_whips.screen.import",px+432,py+10,100,22,b -> importDraft()).active=editable;
        addButton("config.better_whips.screen.export",px+544,py+10,100,22,b -> exportDraft()).active=globalScope || hasServerState;
        int right = px + 214;
        if (section == Section.GENERAL) {
            addToggle("config.better_whips.screen.enchantable", 0, right + 20, py + 122, 390, editable);
            addToggle("config.better_whips.screen.offhand", 1, right + 20, py + 155, 390, editable);
            addToggle("config.better_whips.screen.mixed_use", 2, right + 20, py + 188, 390, editable);
            addToggle("config.better_whips.screen.slow_while_using", 3, right + 20, py + 221, 390, editable);
            addToggle("config.better_whips.screen.wither_break_blocks", 4, right + 20, py + 254, 390, editable);
            if(!globalScope && minecraft.hasSingleplayerServer())
                addButton("config.better_whips.screen.inherit_global",px+17,py+122,176,25,b -> {loadDraft(WhipDamageConfig.globalSnapshot()); status=Component.translatable("config.better_whips.screen.inherit_draft");rebuildWidgets();}).active=editable;
        } else {
            List<Weapon> list = currentWeapons();
            int selected = selectionIndex();
            int first = scrollIndex();
            for (int i = first; i < list.size() && i < first + SIDEBAR_VISIBLE; i++) {
                int index = i;
                Button button = Button.builder(Component.translatable(list.get(i).nameKey()),
                                pressed -> selectWeapon(index))
                        .bounds(px + 17, py + 81 + (i - first) * 23, SIDEBAR_WIDTH - 14, 21).build();
                button.active = selected != i;
                addRenderableWidget(button);
            }
            if (list.size() > SIDEBAR_VISIBLE) {
                Button previous = addButton("config.better_whips.screen.scroll_up",
                        px + 20, py + 318, 78, 18, button -> scrollList(-1));
                previous.active = first > 0;
                Button next = addButton("config.better_whips.screen.scroll_down",
                        px + 112, py + 318, 78, 18, button -> scrollList(1));
                next.active = first + SIDEBAR_VISIBLE < list.size();
            }
            if (!list.isEmpty()) {
                Weapon selectedWeapon = list.get(Math.min(selected, list.size() - 1));
                boolean relay=selectedWeapon.id().equals("crimson_relay");
                if(relay){
                    for(int i=0;i<5;i++){
                        final int tab=i;
                        addButton("config.better_whips.relay.tab"+i,px+228+i*83,py+98,80,20,b->{
                            collectFields();relayPage=tab;status=Component.empty();rebuildWidgets();
                        }).active=tab!=relayPage;
                    }
                    for(int i=0;i<3;i++){
                        final int index=i;
                        var btn=addButton(localKey(index),px+363+i*94,py+71,92,20,b->{
                            com.betterwhips.config.WhipShadowConfig.toggle(index);
                            b.setMessage(Component.translatable(localKey(index)));
                        });
                        btn.active=com.betterwhips.config.WhipShadowConfig.SPEC.isLoaded();
                    }
                }
                int y = py + (relay?126:131);
                int step = selectedWeapon.entries().size() > 4 ? 23 : 41;
                for (WhipDamageConfig.NumericEntry entry : selectedWeapon.entries()) {
                    if(relay&&com.betterwhips.config.RelayOption.page(entry.translationKey())!=relayPage)continue;
                    String key = fieldLabel(entry);
                    EditBox input = new EditBox(font, right + 304, y - 5, 100, step == 23 ? 20 : 22,
                            Component.translatable(key));
                    input.setMaxLength(32);
                    input.setValue(drafts.getOrDefault(entry.translationKey(), ""));
                    input.setFilter(text -> text.isEmpty() || text.matches("\\d*(\\.\\d*)?([eE][+-]?\\d*)?"));
                    input.setEditable(editable);
                    addRenderableWidget(input);
                    if(relay)input.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(
                        "config.better_whips.relay.range_hint",display(entry.min()),display(entry.max()),display(entry.defaultValue()))));
                    fields.add(new Field(entry, input, y + 1, key));
                    y += step;
                }
            }
        }

        Button reset = addButton("config.better_whips.screen.reset_selected", px + 217,
                py + 330, 140, 24, button -> resetSelected());
        reset.active = editable;
        Button save = addButton("config.better_whips.screen.save_all", px + 368,
                py + 330, 116, 24, button -> saveAll());
        save.active = editable;
        addButton("gui.done", px + 495, py + 330, 148, 24, button -> onClose());
    }

    private Button addButton(String translationKey, int x, int y, int w, int h,
                             Button.OnPress callback) {
        return addRenderableWidget(Button.builder(Component.translatable(translationKey), callback)
                .bounds(x, y, w, h).build());
    }

    private void addToggle(String key, int index, int x, int y, int width, boolean editable) {
        Button button = Button.builder(toggleLabel(key, index), clicked -> {
            switch (index) {
                case 0 -> enchantableDraft = !enchantableDraft;
                case 1 -> offhandDraft = !offhandDraft;
                case 2 -> mixedUseDraft = !mixedUseDraft;
                case 3 -> slowWhileUsingDraft = !slowWhileUsingDraft;
                case 4 -> witherBreakBlocksDraft = !witherBreakBlocksDraft;
                default -> { return; }
            }
            clicked.setMessage(toggleLabel(key, index));
            status = Component.empty();
        }).bounds(x, y, width, 25).build();
        button.active = editable;
        addRenderableWidget(button);
    }

    private Component toggleLabel(String key, int index) {
        boolean selected = switch (index) {
            case 0 -> enchantableDraft;
            case 1 -> offhandDraft;
            case 2 -> mixedUseDraft;
            case 3 -> slowWhileUsingDraft;
            case 4 -> witherBreakBlocksDraft;
            default -> false;
        };
        return Component.translatable(key, Component.translatable(selected
                ? "config.better_whips.screen.enabled" : "config.better_whips.screen.disabled_value"));
    }

    private String localKey(int i){
        return "config.better_whips.relay.local"+i+(com.betterwhips.config.WhipShadowConfig.local(i)?".on":".off");
    }
    private String fieldLabel(WhipDamageConfig.NumericEntry entry) {
        if(entry.translationKey().startsWith("config.better_whips.relay."))return entry.translationKey();
        if (entry.translationKey().contains(".sculk_melee.") || entry.translationKey().contains(".sculk_sonic.")
                || entry.translationKey().contains(".undead_multiplier.")) return entry.translationKey();
        if (entry.translationKey().contains(".special_effect_damage."))
            return entry.id().equals("possession") ? "config.better_whips.screen.field.omen_damage"
                    : "config.better_whips.screen.field.reap_damage";
        if (entry.translationKey().contains(".summon_mark_damage."))
            return "config.better_whips.screen.field.mark_damage";
        if (entry.translationKey().contains(".attack_speed."))
            return "config.better_whips.screen.field.attack_speed";
        if (entry.id().equals("royal_slime_whip_speed"))
            return "config.better_whips.screen.field.speed_damage";
        return "config.better_whips.screen.field.base_damage";
    }

    private List<Weapon> currentWeapons() { return section == Section.CROSSOVER ? crossover : whips; }
    private int selectionIndex() { return section == Section.CROSSOVER ? crossoverSelection : normalSelection; }
    private int scrollIndex() { return section == Section.CROSSOVER ? crossoverScroll : normalScroll; }

    private void collectFields() {
        for (Field field : fields) drafts.put(field.entry().translationKey(), field.box().getValue());
    }

    private void switchSection(Section next) {
        collectFields();
        section = next;
        status = Component.empty();
        rebuildWidgets();
    }

    private void selectWeapon(int index) {
        collectFields();
        if (section == Section.CROSSOVER) crossoverSelection = index;
        else normalSelection = index;
        status = Component.empty();
        rebuildWidgets();
    }

    private void scrollList(int amount) {
        int next = Math.max(0, Math.min(Math.max(0, currentWeapons().size() - SIDEBAR_VISIBLE),
                scrollIndex() + amount));
        if (next == scrollIndex()) return;
        collectFields();
        if (section == Section.CROSSOVER) crossoverScroll = next;
        else normalScroll = next;
        rebuildWidgets();
    }

    private void resetSelected() {
        if (section == Section.GENERAL) {
            enchantableDraft = true;
            offhandDraft = true;
            mixedUseDraft = true;
            slowWhileUsingDraft = true;
            witherBreakBlocksDraft = true;
            rebuildWidgets();
        } else {
            for (Field field : fields) {
                String defaultText = display(field.entry().defaultValue());
                exact.put(field.entry().translationKey(),field.entry().defaultValue());
                field.box().setValue(defaultText);
                drafts.put(field.entry().translationKey(), defaultText);
            }
        }
        status = Component.translatable("config.better_whips.screen.reset_draft");
    }

    private static String display(double v) {
        String text=WhipDamageConfig.formatInput(v);

        if(text.length()>12 && v>=0.001D) return WhipDamageConfig.format(v);
        if(text.length()>30) return Double.toString(v);
        return text;
    }

    private void loadDraft(WhipConfigSnapshot snapshot) {
        baseline=snapshot;
        var entries=WhipDamageConfig.allEntries();
        for(int i=0;i<entries.size();i++) {
            String key=entries.get(i).translationKey(); double v=snapshot.value(i);
            exact.put(key,v); drafts.put(key,display(v));
        }
        enchantableDraft=snapshot.enchantable; offhandDraft=snapshot.offhand;
        mixedUseDraft=snapshot.mixedUse; slowWhileUsingDraft=snapshot.slow; witherBreakBlocksDraft=snapshot.witherBreakBlocks;
    }

    private WhipConfigSnapshot parseDraft() {
        collectFields();
        var entries=WhipDamageConfig.allEntries(); double[] parsed=new double[entries.size()];
        for(int i=0;i<entries.size();i++) {
            var entry=entries.get(i); String key=entry.translationKey();
            try {
                String text=drafts.get(key); Double original=exact.get(key);
                double value=original!=null && display(original).equals(text)?original:Double.parseDouble(text);
                if(!entry.valid(value)) throw new NumberFormatException();
                parsed[i]=value;
            } catch(NumberFormatException|NullPointerException ex) {
                status=Component.translatable("config.better_whips.screen.invalid_field",Component.translatable(entry.translationKey()));
                return null;
            }
        }
        return new WhipConfigSnapshot(baseline.allowEditing,enchantableDraft,offhandDraft,mixedUseDraft,slowWhileUsingDraft,witherBreakBlocksDraft,parsed);
    }
    private void saveAll() {
        if(!canEdit())return;
        WhipConfigSnapshot snapshot=parseDraft(); if(snapshot==null)return;
        if(globalScope) {
            try {WhipDamageConfig.saveGlobal(snapshot);loadDraft(snapshot);status=Component.translatable("config.better_whips.screen.saved");rebuildWidgets();}
            catch(RuntimeException ex){status=Component.translatable("config.better_whips.screen.save_failed");}
        } else {
            pending=true; waitingTicks=0;
            status=Component.translatable("config.better_whips.screen.waiting");
            WhipConfigNetwork.edit(revision,snapshot); rebuildWidgets();
        }
    }
    private void switchScope() {
        if(!minecraft.hasSingleplayerServer()||pending)return;

        globalScope=!globalScope;
        if(globalScope)loadDraft(WhipDamageConfig.globalSnapshot());
        else {
            var state=WhipConfigClient.state();
            hasServerState=state!=null;
            if(state!=null){revision=state.revision();loadDraft(state.values());}
            WhipConfigNetwork.query();
        }
        status=Component.translatable("config.better_whips.screen.scope_switched"); rebuildWidgets();
    }
    private void importDraft() {
        if(!canEdit())return;
        try {
            WhipConfigSnapshot imported=WhipConfigSnapshot.decode(minecraft.keyboardHandler.getClipboard(),baseline,true);
            loadDraft(new WhipConfigSnapshot(baseline.allowEditing,imported.enchantable,imported.offhand,imported.mixedUse,imported.slow,imported.witherBreakBlocks,imported.values()));
            status=Component.translatable("config.better_whips.screen.imported"); rebuildWidgets();
        } catch(Exception ex){status=Component.translatable("config.better_whips.screen.import_failed");}
    }
    private void exportDraft() {
        WhipConfigSnapshot snapshot=parseDraft(); if(snapshot==null)return;
        minecraft.keyboardHandler.setClipboard(snapshot.encode());
        status=Component.translatable("config.better_whips.screen.exported");
    }
    private boolean canEdit() {
        if(minecraft==null||pending)return false;
        if(globalScope)return WhipDamageConfig.isLoaded() && (minecraft.getConnection()==null||minecraft.hasSingleplayerServer());
        var state=WhipConfigClient.state(); return hasServerState && state!=null && state.editable();
    }
    @Override public void tick() {
        super.tick();
        var state=WhipConfigClient.state();
        if(state!=null && state!=seen) {
            var previous=seen; seen=state;
            if(!globalScope) {
                if(!hasServerState || pending || state.revision()!=revision || previous==null || state.editable()!=previous.editable()) {
                    boolean wasPending=pending;
                    pending=false; hasServerState=true; revision=state.revision(); loadDraft(state.values());
                    status=Component.translatable(switch(state.result()){
                        case 1 -> "config.better_whips.screen.saved";
                        case 2 -> "config.better_whips.screen.denied";
                        case 3 -> "config.better_whips.screen.conflict";
                        case 4 -> "config.better_whips.screen.save_failed";
                        default -> wasPending?"config.better_whips.screen.conflict":"config.better_whips.screen.synced";
                    }); rebuildWidgets();
                }
            }
        }
        if(pending && ++waitingTicks>200) {pending=false; status=Component.translatable("config.better_whips.screen.timeout");rebuildWidgets();WhipConfigNetwork.query();}
    }

    @Override
    public void resize(Minecraft minecraft, int width, int height) {
        collectFields();
        super.resize(minecraft, width, height);
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        backgroundBlur.close();
        super.removed();
    }

    private double local(double coordinate) { return coordinate / uiScale; }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return super.mouseClicked(local(mouseX), local(mouseY), button);
    }
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return super.mouseReleased(local(mouseX), local(mouseY), button);
    }
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return super.mouseDragged(local(mouseX), local(mouseY), button, local(dragX), local(dragY));
    }
    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        super.mouseMoved(local(mouseX), local(mouseY));
    }
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        double x = local(mouseX), y = local(mouseY);
        if (section != Section.GENERAL && x >= px + 12 && x < px + 208
                && y >= py + 76 && y < py + 337) {
            scrollList(amount > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(x, y, amount);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {

        if (minecraft.level == null) renderBackground(graphics);
        backgroundBlur.render(minecraft, graphics, partialTick);

        graphics.fill(0, 0, width, height, 0x66000000);
        graphics.pose().pushPose();
        graphics.pose().scale(uiScale, uiScale, 1.0F);
        graphics.fill(px + 13, py + 64, px + PANEL_WIDTH - 13, py + 65, 0xFF384554);
        graphics.drawString(font, title, px + 18, py + 16, TEXT, false);

        if (section == Section.GENERAL) {
            graphics.drawString(font, Component.translatable("config.better_whips.screen.general_heading"),
                    px + 235, py + 88, ACCENT, false);
        } else {
            List<Weapon> weapons = currentWeapons();
            if (!weapons.isEmpty()) {
                Weapon weapon = weapons.get(Math.min(selectionIndex(), weapons.size() - 1));
                graphics.drawString(font, Component.translatable(weapon.nameKey()),
                        px + 232, py + (weapon.id().equals("crimson_relay")?77:91), ACCENT, false);
                if(!weapon.id().equals("crimson_relay"))graphics.drawString(font, Component.translatable("config.better_whips.screen.weapon_hint"),
                        px + 232, py + 109, MUTED, false);
                for (Field field : fields) {
                    graphics.drawString(font, Component.translatable(field.labelKey()),
                            px + 232, field.labelY(), TEXT, false);
                }
            }
        }
        if (!canEdit() && !pending) {
            String key = globalScope ? "config.better_whips.screen.not_loaded"
                    : !hasServerState ? "config.better_whips.screen.waiting"
                    : !WhipDamageConfig.allowInGameConfig() ? "config.better_whips.screen.disabled"
                    : "config.better_whips.screen.read_only";
            graphics.drawString(font, Component.translatable(key), px + 232, py + 292, 0xFFE4B874, false);
        } else if (!status.getString().isEmpty()) {
            graphics.drawString(font, status, px + 232, py + 292, ACCENT, false);
        }
        super.render(graphics, (int) Math.round(local(mouseX)), (int) Math.round(local(mouseY)), partialTick);
        graphics.pose().popPose();
    }
}
