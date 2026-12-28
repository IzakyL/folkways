package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Plates;
import io.github.izakyl.folkways.core.front.api.ui.Signs;
import io.github.izakyl.folkways.core.front.client.ColonyLookCard.Row;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Places a card's rows in card-local units, top-left at 0,0: words, goods, the job and its progress down the left,
 * vitals stacked small on the right, the shorter column centred against the taller.
 */
final class LookCardLayout {
    private static final int LINE_HEIGHT = Plates.LINE;
    /** How wide a line of words runs before it is parted, in the font's pixels. */
    static final int LINE_WIDTH = 150;
    /** What parts a long line, as a facility's description strings its figures together. */
    private static final String PARTS = " · ";
    /** What leads each line a long line is parted into after its first. */
    private static final String CONTINUED = "  ";
    private static final int TEXT_INK = 8;
    private static final int PROGRESS_HEIGHT = 2;
    private static final int PROGRESS_ROW = PROGRESS_HEIGHT + 2;
    private static final int GAUGE_PITCH = GaugeIcons.ICON;
    private static final int COLUMN_GAP = 8;
    static final int ITEM_SIZE = 16;
    private static final int GOODS_GAP = 5;
    private static final int GOODS_ROW = ITEM_SIZE + 2;
    static final int GRID_COLUMNS = 4;
    /** A meter's bed and fill, as a card's page draws them. */
    static final int PROGRESS_TRACK = Inks.BED;
    static final int PROGRESS_FILL = Inks.GOOD;

    private LookCardLayout() {
    }

    record Laid(int width, int height, List<Piece> pieces) {
    }

    sealed interface Piece {

        record Text(int x, int y, String text, int color) implements Piece {
        }

        record Fill(int x0, int y0, int x1, int y1, int color) implements Piece {
        }

        record Icon(int x, int y, int width, int height, ResourceLocation sprite) implements Piece {
        }

        record Item(int x, int y, int size, ItemStack stack) implements Piece {
        }

        /** An item's count, at the item's top-left x,y, drawn small over its corner in front of the item. */
        record Count(int x, int y, String text, int color) implements Piece {
        }
    }

    static Laid of(Font font, List<Row> rows) {
        List<Row> words = new ArrayList<>();
        List<Row.Gauge> gauges = new ArrayList<>();
        for (Row row : rows) {
            if (row instanceof Row.Gauge gauge) {
                gauges.add(gauge);
            } else if (row instanceof Row.Text text) {
                words.addAll(wrapped(font, text));
            } else {
                words.add(row);
            }
        }

        int leftWidth = 0;
        int leftHeight = 0;
        for (Row row : words) {
            int width;
            if (row instanceof Row.Text text) {
                width = font.width(text.text());
            } else if (row instanceof Row.Goods goods) {
                width = goodsWidth(font, goods);
            } else if (row instanceof Row.Grid grid) {
                width = gridWidth(font, grid);
            } else if (row instanceof Row.Signs signs) {
                width = Signs.lay(font, signs.signs()).width();
            } else if (row instanceof Row.Bar bar) {
                width = 0;
            } else if (row instanceof Row.Gauge gauge) {
                throw new IllegalStateException("gauges go on the right");
            } else {
                throw new IllegalStateException("Unexpected row: " + row);
            }
            leftWidth = Math.max(leftWidth, width);
            leftHeight += pitch(row);
        }
        if (!words.isEmpty()) {
            leftHeight -= pitch(words.get(words.size() - 1)) - ink(words.get(words.size() - 1));
        }
        int rightHeight = gauges.isEmpty() ? 0 : gauges.size() * GAUGE_PITCH - (GAUGE_PITCH - GaugeIcons.ICON);
        int height = Math.max(leftHeight, rightHeight);
        int rightX = gauges.isEmpty() ? leftWidth : words.isEmpty() ? 0 : leftWidth + COLUMN_GAP;
        int width = gauges.isEmpty() ? leftWidth : rightX + GaugeIcons.WIDTH;

        List<Piece> pieces = new ArrayList<>();
        int y = (height - leftHeight) / 2;
        for (Row row : words) {
            if (row instanceof Row.Text text) {
                pieces.add(new Piece.Text(0, y, text.text(), text.color()));
                y += LINE_HEIGHT;
            } else if (row instanceof Row.Bar bar) {
                bar(pieces, 0, y, leftWidth, PROGRESS_HEIGHT, bar.fill(), PROGRESS_FILL, PROGRESS_TRACK);
                y += PROGRESS_ROW;
            } else if (row instanceof Row.Goods goods) {
                goods(pieces, font, goods, y);
                y += GOODS_ROW;
            } else if (row instanceof Row.Grid grid) {
                grid(pieces, font, grid, y);
                y += pitch(grid);
            } else if (row instanceof Row.Signs signs) {
                signs(pieces, font, signs, y);
                y += GOODS_ROW;
            } else if (row instanceof Row.Gauge gauge) {
                throw new IllegalStateException("gauges go on the right");
            }
        }

        y = (height - rightHeight) / 2;
        for (Row.Gauge gauge : gauges) {
            pieces.add(new Piece.Icon(rightX, y, GaugeIcons.ICON, GaugeIcons.ICON, gauge.meter().icon()));
            int barX = rightX + GaugeIcons.ICON + GaugeIcons.GAP;
            int barY = y + (GaugeIcons.ICON - GaugeIcons.BAR_HEIGHT + 1) / 2;
            bar(pieces, barX, barY, GaugeIcons.BAR_WIDTH, GaugeIcons.BAR_HEIGHT, gauge.fill(),
                gauge.meter().color(), GaugeIcons.TRACK_COLOR);
            y += GAUGE_PITCH;
        }
        return new Laid(width, height, List.copyOf(pieces));
    }

    /**
     * A line of words no wider than {@link #LINE_WIDTH}: a long one is parted where its parts are, at the dots between
     * them, as many to a line as fit, and a part still too wide wraps at its spaces.
     */
    static List<Row.Text> wrapped(Font font, Row.Text text) {
        if (font.width(text.text()) <= LINE_WIDTH) {
            return List.of(text);
        }
        // Lines after the first stand indented under it, so the parts of one figure read as its own.
        List<Row.Text> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String part : text.text().split(Pattern.quote(PARTS))) {
            String lead = lines.isEmpty() ? "" : CONTINUED;
            String joined = line.isEmpty() ? lead + part : line + PARTS + part;
            if (font.width(joined) <= LINE_WIDTH) {
                line.setLength(0);
                line.append(joined);
                continue;
            }
            if (!line.isEmpty()) {
                lines.add(new Row.Text(line.toString(), text.color()));
                line.setLength(0);
            }
            String indent = lines.isEmpty() ? "" : CONTINUED;
            if (font.width(indent + part) <= LINE_WIDTH) {
                line.append(indent).append(part);
            } else {
                // A part too long for a line wraps at its spaces, every line of it at the part's own indent.
                font.getSplitter().splitLines(part, LINE_WIDTH, Style.EMPTY).forEach(cut ->
                    lines.add(new Row.Text(indent + cut.getString(), text.color())));
            }
        }
        if (!line.isEmpty()) {
            lines.add(new Row.Text(line.toString(), text.color()));
        }
        return lines;
    }

    private static int pitch(Row row) {
        if (row instanceof Row.Text text) {
            return LINE_HEIGHT;
        } else if (row instanceof Row.Bar bar) {
            return PROGRESS_ROW;
        } else if (row instanceof Row.Goods goods) {
            return GOODS_ROW;
        } else if (row instanceof Row.Grid grid) {
            return gridRows(grid) * GOODS_ROW;
        } else if (row instanceof Row.Signs signs) {
            return GOODS_ROW;
        } else if (row instanceof Row.Gauge gauge) {
            return GAUGE_PITCH;
        } else {
            throw new IllegalStateException("Unexpected row: " + row);
        }
    }

    private static int ink(Row row) {
        if (row instanceof Row.Text text) {
            return TEXT_INK;
        } else if (row instanceof Row.Bar bar) {
            return PROGRESS_HEIGHT;
        } else if (row instanceof Row.Goods goods) {
            return ITEM_SIZE;
        } else if (row instanceof Row.Grid grid) {
            return (gridRows(grid) - 1) * GOODS_ROW + ITEM_SIZE;
        } else if (row instanceof Row.Signs signs) {
            return Signs.HEIGHT;
        } else if (row instanceof Row.Gauge gauge) {
            return GaugeIcons.ICON;
        } else {
            throw new IllegalStateException("Unexpected row: " + row);
        }
    }

    private static int goodsWidth(Font font, Row.Goods goods) {
        int width = 0;
        for (String count : goods.counts()) {
            width += ITEM_SIZE + GOODS_GAP;
        }
        return Math.max(0, width - GOODS_GAP);
    }

    private static int gridRows(Row.Grid grid) {
        return Math.max(1, (grid.stacks().size() + GRID_COLUMNS - 1) / GRID_COLUMNS);
    }

    private static int gridCell(Font font, Row.Grid grid) {
        return ITEM_SIZE;
    }

    private static int gridWidth(Font font, Row.Grid grid) {
        int columns = Math.min(GRID_COLUMNS, grid.stacks().size());
        return columns == 0 ? 0 : columns * (gridCell(font, grid) + GOODS_GAP) - GOODS_GAP;
    }

    /** Goods in rows of {@link #GRID_COLUMNS}, each icon with its count in its corner. */
    private static void grid(List<Piece> pieces, Font font, Row.Grid grid, int y) {
        int cell = gridCell(font, grid) + GOODS_GAP;
        for (int at = 0; at < grid.stacks().size(); at++) {
            int x = at % GRID_COLUMNS * cell;
            int top = y + at / GRID_COLUMNS * GOODS_ROW;
            ware(pieces, font, x, top, grid.stacks().get(at), grid.counts().get(at));
        }
    }

    /** Each stack's icon with its count over its corner. */
    private static void goods(List<Piece> pieces, Font font, Row.Goods goods, int y) {
        int x = 0;
        for (int at = 0; at < goods.stacks().size(); at++) {
            String count = goods.counts().get(at);
            ware(pieces, font, x, y, goods.stacks().get(at), count);
            x += ITEM_SIZE + GOODS_GAP;
        }
    }

    // An icon and its count, placed as Signs places a ware's.
    private static void ware(List<Piece> pieces, Font font, int x, int y, ItemStack stack, String count) {
        pieces.add(new Piece.Item(x, y, ITEM_SIZE, stack));
        if (!count.isEmpty()) {
            pieces.add(new Piece.Count(x, y, count, ColonyLookCard.TITLE_COLOR));
        }
    }

    private static void signs(List<Piece> pieces, Font font, Row.Signs signs, int y) {
        for (Signs.Placed placed : Signs.lay(font, signs.signs()).placed()) {
            if (placed instanceof Signs.Placed.Glyph glyph) {
                pieces.add(new Piece.Icon(glyph.x(), y + glyph.y(), glyph.width(), glyph.height(), glyph.sprite()));
            } else if (placed instanceof Signs.Placed.Item item) {
                pieces.add(new Piece.Item(item.x(), y + item.y(), ITEM_SIZE, item.stack()));
            } else if (placed instanceof Signs.Placed.Text text) {
                pieces.add(new Piece.Text(text.x(), y + text.y(), text.text(), text.color()));
            } else if (placed instanceof Signs.Placed.Count count) {
                pieces.add(new Piece.Count(count.x(), y + count.y(), count.text(), count.color()));
            }
        }
    }

    /**
     * One line of signs no wider than {@code room}, an ellipsis for what is left off: as short as a line of words
     * when it is only words, as tall as an item when it holds one.
     */
    static Laid line(Font font, List<Signs.Sign> signs, int room) {
        Signs.Laid laid = Signs.lay(font, signs, room);
        boolean words = laid.placed().stream().allMatch(Signs.Placed.Text.class::isInstance);
        int lift = words ? (ITEM_SIZE - TEXT_INK) / 2 : 0;
        List<Piece> pieces = new ArrayList<>();
        for (Signs.Placed placed : laid.placed()) {
            if (placed instanceof Signs.Placed.Glyph glyph) {
                pieces.add(new Piece.Icon(glyph.x(), glyph.y(), glyph.width(), glyph.height(), glyph.sprite()));
            } else if (placed instanceof Signs.Placed.Item item) {
                pieces.add(new Piece.Item(item.x(), item.y(), ITEM_SIZE, item.stack()));
            } else if (placed instanceof Signs.Placed.Text text) {
                pieces.add(new Piece.Text(text.x(), text.y() - lift, text.text(), text.color()));
            } else if (placed instanceof Signs.Placed.Count count) {
                pieces.add(new Piece.Count(count.x(), count.y(), count.text(), count.color()));
            }
        }
        return new Laid(laid.width(), words ? TEXT_INK : ITEM_SIZE, List.copyOf(pieces));
    }

    /** The filled part and the track beside it, never overlapping, so neither depends on draw order. */
    private static void bar(List<Piece> pieces, int x, int y, int width, int height, float fill, int color, int track) {
        int split = x + Math.round(width * net.minecraft.util.Mth.clamp(fill, 0.0F, 1.0F));
        if (split > x) {
            pieces.add(new Piece.Fill(x, y, split, y + height, color));
        }
        if (split < x + width) {
            pieces.add(new Piece.Fill(split, y, x + width, y + height, track));
        }
    }
}
