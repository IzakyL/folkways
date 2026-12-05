package io.github.izakyl.folkways.core.front.api.ui;

/**
 * The inks words and marks are set in on the desk's dark glass, matched to its stylesheet. Each stays legible, at
 * 4.5:1 or better, on a plate at its least opacity over the brightest ground: snow under a noon sky.
 */
public final class Inks {
    /** Ordinary words. */
    public static final int TEXT = 0xFFF0EEE6;
    /** A title, what the rest is of. */
    public static final int TITLE = 0xFFFFFFFF;
    /** Words that say less: labels, notes, what is unset. */
    public static final int QUIET = 0xFFC1C5C3;
    /** What cannot be used now; it need only be told apart from what can. */
    public static final int PALE = 0xFF8A8A8A;
    /**
     * A section heading: a pale cousin of the selection line, so a heading reads apart from both the words under it
     * and the quiet notes among them, which a warm grey between the two did not.
     */
    public static final int HEADING = 0xFFA9CBB9;
    /** The flat selection line of the overhead tools. */
    public static final int SELECTED = 0xFF83C1A3;
    public static final int PLATE = 0xCC080C0D;
    public static final int HOVER = 0xE6080C0D;
    /** Trouble, refusal, what is missing. */
    public static final int BAD = 0xFFFF8F7A;
    /** What is well, or switched on. */
    public static final int GOOD = 0xFF9BDB7F;
    /** A lamp that is out: a switch that is off; it reads as the lamp's place, not as a state of its own. */
    public static final int UNLIT = 0xFF4E5452;
    /** What is under way. */
    public static final int BUSY = 0xFFF2C45A;
    /** Words that open something. */
    public static final int LINK = 0xFF8CC8FF;
    /** The bed under a meter's fill, and other faint glass. */
    public static final int BED = 0x40FFFFFF;
    /** The dark tab a key's name is printed on, over an icon, a chip or a line of words. */
    public static final int KEY_TAB = HOVER;
    /** A popup's plate: darker than a window's, as it stands over windows and the world both. */
    public static final int POPUP = 0xE6080C0D;

    private Inks() {
    }
}
