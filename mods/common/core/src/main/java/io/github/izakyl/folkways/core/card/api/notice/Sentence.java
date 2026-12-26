package io.github.izakyl.folkways.core.card.api.notice;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.item.api.ItemStacks;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.resident.api.Doing;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Something told in pictures, read left to right: glyphs, items with their counts, an arrow from what is used to
 * what is made with a plus between the items on either side of it, and words where no picture will do. A glyph is a gui sprite by id, a doing's
 * {@code <namespace>:doing/<path>} and anything else's {@code <namespace>:glyph/<name>}; where the sprite is not
 * drawn, the glyph says its {@code otherwise} words, or nothing.
 */
public record Sentence(List<Token> tokens) {
    private static final String AS_IS = "folkways.sign.as_is";

    public static final int MOST = 24;
    public static final Sentence EMPTY = new Sentence(List.of());
    public static final Token PLUS = new Token.Plus();
    public static final Token YIELDS = new Token.Yields();

    public sealed interface Token {

        record Glyph(ResourceLocation sprite, Optional<Notice> otherwise) implements Token {
        }

        /** An item and how many; a count of one or none shows the item alone. */
        record Ware(ResourceLocation item, long count, Optional<CustomData> appearance) implements Token {
            public Ware(ResourceLocation item, long count) {
                this(item, count, Optional.empty());
            }

            public static Ware of(ItemStack stack, long count, HolderLookup.Provider registries) {
                return new Ware(
                    BuiltInRegistries.ITEM.getKey(stack.getItem()),
                    count,
                    ItemStacks.isDefault(stack)
                    ? Optional.empty()
                    : Optional.of(CustomData.of((CompoundTag) StackIdentity.save(registries, stack.copyWithCount(1)))));
            }

            public ItemStack stack(HolderLookup.Provider registries) {
                return appearance
                    .map(data -> StackIdentity.readOptional(registries, data.copyTag()))
                    .orElseGet(() -> new ItemStack(BuiltInRegistries.ITEM.get(item)));
            }
        }

        record Plus() implements Token {
        }

        record Yields() implements Token {
        }

        record Word(Notice notice) implements Token {
        }
    }

    public Sentence {
        tokens = List.copyOf(tokens.size() > MOST ? tokens.subList(0, MOST) : tokens);
    }

    public static Sentence of(Token... tokens) {
        return new Sentence(List.of(tokens));
    }

    public static Token glyph(String name) {
        return glyph(PlatformIds.of(FolkwaysCoreMod.MOD_ID, "glyph/" + name));
    }

    public static Token glyph(ResourceLocation sprite) {
        return new Token.Glyph(sprite, Optional.empty());
    }

    public static Token glyph(ResourceLocation sprite, Notice otherwise) {
        return new Token.Glyph(sprite, Optional.of(otherwise));
    }

    /** The doing's own glyph, or its name where it has none. */
    public static Token doing(ResourceLocation what) {
        return new Token.Glyph(sprite(what), Optional.of(Doings.said(what, Optional.empty())));
    }

    public static Token ware(ResourceLocation item, long count) {
        return new Token.Ware(item, count);
    }

    public static Token ware(ItemStack stack, HolderLookup.Provider registries) {
        return Token.Ware.of(stack, stack.getCount(), registries);
    }

    public static Token word(Notice notice) {
        return new Token.Word(notice);
    }

    /** A bare word: a name or a number, said as it is. */
    public static Token word(Notice.Arg said) {
        return new Token.Word(new Notice(AS_IS, List.of(said)));
    }

    /** {@code lead}, then the wares side by side: a plus is only said where items turn into others. */
    public static Sentence wares(Token lead, List<Token.Ware> wares) {
        List<Token> tokens = new ArrayList<>();
        tokens.add(lead);
        tokens.addAll(wares);
        return new Sentence(tokens);
    }

    /** What is used, an arrow, and what is made. */
    public static Sentence turning(List<Token.Ware> used, List<Token.Ware> made) {
        List<Token> tokens = new ArrayList<>();
        joined(tokens, used);
        tokens.add(YIELDS);
        joined(tokens, made);
        return new Sentence(tokens);
    }

    /**
     * A doing told in pictures: the doing's glyph and the items it works on, or for work that turns some items into
     * others, the ones it uses, an arrow, and the ones it makes. A doing on the way to a job is the glyph of how the
     * body goes, then the job. Work with no items to show says its name in words after its glyph.
     */
    public static Sentence of(Doing doing) {
        List<Token> tokens = new ArrayList<>();
        Optional<ResourceLocation> toward = doing.toward();
        if (toward.isPresent()) {
            tokens.add(doing(doing.what()));
            job(tokens, toward.get(), doing);
        } else {
            job(tokens, doing.what(), doing);
        }
        return new Sentence(tokens);
    }

    public Sentence then(Token... more) {
        List<Token> joined = new ArrayList<>(tokens);
        joined.addAll(List.of(more));
        return new Sentence(joined);
    }

    public Sentence then(Sentence more) {
        List<Token> joined = new ArrayList<>(tokens);
        joined.addAll(more.tokens);
        return new Sentence(joined);
    }

    public boolean isEmpty() {
        return tokens.isEmpty();
    }

    private static void job(List<Token> tokens, ResourceLocation what, Doing doing) {
        List<Token.Ware> used = known(doing.wares().used());
        List<Token.Ware> made = known(doing.wares().made());
        if (!used.isEmpty() && !made.isEmpty()) {
            tokens.addAll(turning(used, made).tokens);
            return;
        }
        List<Token.Ware> goods = used.isEmpty() ? made : used;
        if (goods.isEmpty()) {
            tokens.add(glyph(sprite(what)));
            tokens.add(word(Doings.said(what, doing.about())));
            return;
        }
        tokens.addAll(wares(doing(what), goods).tokens);
    }

    private static List<Token.Ware> known(List<Doing.Ware> wares) {
        List<Token.Ware> known = new ArrayList<>();
        for (Doing.Ware ware : wares) {
            if (BuiltInRegistries.ITEM.get(ware.item()) != Items.AIR) {
                known.add(new Token.Ware(ware.item(), ware.count()));
            }
        }
        return known;
    }

    private static void joined(List<Token> tokens, List<Token.Ware> wares) {
        for (int at = 0; at < wares.size(); at++) {
            if (at > 0) {
                tokens.add(PLUS);
            }
            tokens.add(wares.get(at));
        }
    }

    private static ResourceLocation sprite(ResourceLocation what) {
        return PlatformIds.of(what.getNamespace(), "doing/" + what.getPath());
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(tokens.size());
        for (Token token : tokens) {
            if (token instanceof Token.Glyph glyph) {
                buffer.writeVarInt(0);
                buffer.writeResourceLocation(glyph.sprite());
                buffer.writeOptional(glyph.otherwise(), (buf, notice) -> notice.encode(buf));
            } else if (token instanceof Token.Ware ware) {
                buffer.writeVarInt(ware.appearance().isPresent() ? 5 : 1);
                buffer.writeResourceLocation(ware.item());
                buffer.writeVarLong(ware.count());
                ware.appearance().ifPresent(data -> buffer.writeNbt(data.copyTag()));
            } else if (token instanceof Token.Plus) {
                buffer.writeVarInt(2);
            } else if (token instanceof Token.Yields) {
                buffer.writeVarInt(3);
            } else if (token instanceof Token.Word word) {
                buffer.writeVarInt(4);
                word.notice().encode(buffer);
            }
        }
    }

    public static Sentence decode(FriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        if (count < 0 || count > MOST) {
            throw new DecoderException("too long a sentence: " + count);
        }
        List<Token> tokens = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            tokens.add(switch (buffer.readVarInt()) {
                case 0 -> new Token.Glyph(buffer.readResourceLocation(), buffer.readOptional(Notice::decode));
                case 1 -> new Token.Ware(buffer.readResourceLocation(), buffer.readVarLong());
                case 2 -> PLUS;
                case 3 -> YIELDS;
                case 4 -> new Token.Word(Notice.decode(buffer));
                case 5 -> new Token.Ware(buffer.readResourceLocation(), buffer.readVarLong(),
                    Optional.of(CustomData.of(Objects.requireNonNull(buffer.readNbt()))));
                default -> throw new DecoderException("no such token in a sentence");
            });
        }
        return new Sentence(tokens);
    }

    public ListTag save() {
        ListTag saved = new ListTag();
        for (Token token : tokens) {
            CompoundTag entry = new CompoundTag();
            if (token instanceof Token.Glyph glyph) {
                entry.putString("glyph", glyph.sprite().toString());
                glyph.otherwise().ifPresent(notice -> entry.put("otherwise", notice.save()));
            } else if (token instanceof Token.Ware ware) {
                entry.putString("ware", ware.item().toString());
                entry.putLong("count", ware.count());
                ware.appearance().ifPresent(data -> entry.put("stack", data.copyTag()));
            } else if (token instanceof Token.Plus) {
                entry.putBoolean("plus", true);
            } else if (token instanceof Token.Yields) {
                entry.putBoolean("yields", true);
            } else if (token instanceof Token.Word word) {
                entry.put("word", word.notice().save());
            }
            saved.add(entry);
        }
        return saved;
    }

    public static Sentence load(ListTag saved) {
        List<Token> tokens = new ArrayList<>();
        for (Tag each : saved) {
            if (!(each instanceof CompoundTag entry)) {
                continue;
            }
            if (entry.contains("glyph")) {
                ResourceLocation sprite = ResourceLocation.tryParse(entry.getString("glyph"));
                if (sprite != null) {
                    tokens.add(new Token.Glyph(sprite, entry.contains("otherwise")
                        ? Optional.of(Notice.load(entry.getCompound("otherwise"))) : Optional.empty()));
                }
            } else if (entry.contains("ware")) {
                ResourceLocation item = ResourceLocation.tryParse(entry.getString("ware"));
                if (item != null) {
                    tokens.add(
                        new Token.Ware(
                        item,
                        entry.getLong("count"),
                        entry.contains("stack", Tag.TAG_COMPOUND)
                        ? Optional.of(CustomData.of(entry.getCompound("stack")))
                        : Optional.empty()));
                }
            } else if (entry.contains("plus")) {
                tokens.add(PLUS);
            } else if (entry.contains("yields")) {
                tokens.add(YIELDS);
            } else if (entry.contains("word")) {
                tokens.add(new Token.Word(Notice.load(entry.getCompound("word"))));
            }
        }
        return new Sentence(tokens);
    }
}
