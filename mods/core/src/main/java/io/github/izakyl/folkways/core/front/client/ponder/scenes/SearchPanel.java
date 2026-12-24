package io.github.izakyl.folkways.core.front.client.ponder.scenes;

import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.ui.screen.FacilityQuery;
import io.github.izakyl.folkways.core.front.ui.screen.RosterQuery;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.element.AnimatedOverlayElementBase;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * A page of the book drawn over a lesson: a search line being typed into, and under it what that search finds. The
 * lines are made up, but the searches over them are the book's own.
 */
@OnlyIn(Dist.CLIENT)
final class SearchPanel extends AnimatedOverlayElementBase {
    static final String WORDS = "folkways.lessons.search.";

    private static final int WIDTH = 176;
    private static final int ROW = 18;
    private static final int PAD = 6;
    private static final int LINE = 12;
    /** Ticks for each letter typed. */
    private static final int LETTER = 2;

    /** A line of the page: its icon and name, what is said of it, and in red what is wrong with it. */
    private record Line(ItemStack icon, Component name, Component about, boolean trouble) {
    }

    private final Component title;
    private final List<Line> lines;
    private final Function<String, Predicate<Integer>> search;
    private String query = "";
    private int since;

    private SearchPanel(Component title, List<Line> lines,
            Function<String, Predicate<Integer>> search) {
        this.title = title;
        this.lines = lines;
        this.search = search;
    }

    static Component word(String key) {
        return Component.translatable(WORDS + key);
    }

    // ---------------------------------------------------------------- the two pages

    record Facility(ItemLike icon, String name, String kind, boolean grouped, boolean trouble) {
        private FacilityQuery.Entry entry() {
            return new FacilityQuery.Entry(word(name).getString(), word(kind).getString(),
                grouped ? List.of(word("group").getString()) : List.of(), trouble ? word("trouble").getString() : "",
                trouble);
        }
    }

    static SearchPanel facilities(List<Facility> facilities) {
        return new SearchPanel(Component.translatable("folkways.tab.facilities"), facilities.stream()
            .map(one -> new Line(new ItemStack(one.icon()), word(one.name()), about(word(one.kind()), one.grouped()),
                one.trouble())).toList(),
            query -> at -> finds(facilities.get(at), query));
    }

    static boolean finds(Facility facility, String query) {
        return FacilityQuery.parse(query).test(facility.entry());
    }

    /** {@code farming} is the resident's priority for it, or 0 where it is not allowed. */
    record Resident(ItemLike icon, String name, String doing, boolean grouped, int farming) {
        private RosterQuery.Entry entry() {
            return new RosterQuery.Entry(word(name).getString(), word(doing).getString(),
                List.of(new RosterQuery.Trade(List.of("farming"), word("farming").getString(), farming)),
                grouped ? List.of(word("group").getString()) : List.of());
        }
    }

    static SearchPanel residents(List<Resident> residents) {
        return new SearchPanel(Component.translatable("folkways.tab.residents"), residents.stream()
            .map(one -> new Line(new ItemStack(one.icon()), word(one.name()), Component.empty().append(word(one.doing()))
                .append(" · ").append(word("farming")).append(" " + (one.farming() > 0 ? one.farming() : "×")),
                false)).toList(),
            query -> at -> RosterQuery.parse(query).test(residents.get(at).entry()));
    }

    private static Component about(Component kind, boolean grouped) {
        return grouped ? Component.empty().append(kind).append(" · ").append(word("group")) : kind;
    }

    // ---------------------------------------------------------------- in a scene

    /** Puts the page on screen in place of the one before it. */
    void open(SceneBuilder scene) {
        scene.addInstruction(playing -> {
            playing.forEach(SearchPanel.class, page -> page.setVisible(false));
            query = "";
            since = playing.getCurrentTime();
            setVisible(true);
            setFade(1);
            playing.addElement(this);
        });
    }

    /** Types a search into the line, and tells how long that takes. */
    int type(SceneBuilder scene, String typed) {
        scene.addInstruction(playing -> {
            query = typed;
            since = playing.getCurrentTime();
        });
        return typed.length() * LETTER;
    }

    @Override
    public void render(PonderScene scene, PonderUI screen, GuiGraphics graphics, float partialTicks, float fade) {
        Font font = Minecraft.getInstance().font;
        int letters = Math.min(query.length(), Math.max(0, scene.getCurrentTime() - since) / LETTER);
        boolean typing = letters < query.length();
        // The list keeps still until the search is typed out.
        Predicate<Integer> found = typing ? at -> true : search.apply(query);
        int height = 3 * PAD + 2 * LINE + 2 + lines.size() * ROW;
        graphics.pose().pushPose();
        graphics.pose().translate(Math.max(8, screen.width / 2 - WIDTH - 76), Math.max(44, (screen.height - height) / 3), 300);
        graphics.fill(0, 0, WIDTH, height, Inks.POPUP);
        graphics.renderOutline(0, 0, WIDTH, height, Inks.BED);
        graphics.drawString(font, title, PAD, PAD, Inks.HEADING, false);
        int y = PAD + LINE;
        graphics.fill(PAD, y, WIDTH - PAD, y + LINE + 2, 0xFF000000);
        graphics.renderOutline(PAD, y, WIDTH - 2 * PAD, LINE + 2, Inks.SELECTED);
        String shown = query.substring(0, letters);
        graphics.drawString(font, query.isEmpty() ? Component.translatable("folkways.picker.search")
            : Component.literal(typing ? shown + "_" : shown), PAD + 3, y + 3, query.isEmpty() ? Inks.PALE : Inks.TITLE, false);
        y += LINE + 2 + PAD;
        for (int at = 0; at < lines.size(); at++) {
            if (!found.test(at)) {
                continue;
            }
            Line line = lines.get(at);
            graphics.renderItem(line.icon(), PAD, y);
            graphics.drawString(font, line.name(), PAD + 20, y + 4, Inks.TEXT, false);
            Component about = line.trouble() ? word("trouble") : line.about();
            graphics.drawString(font, about, WIDTH - PAD - font.width(about), y + 4,
                line.trouble() ? Inks.BAD : Inks.QUIET, false);
            y += ROW;
        }
        graphics.pose().popPose();
    }
}
