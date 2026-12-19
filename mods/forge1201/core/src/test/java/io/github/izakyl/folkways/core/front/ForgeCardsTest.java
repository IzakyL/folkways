package io.github.izakyl.folkways.core.front;

import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.api.CardCodec;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.engine.colony.SchemaCards;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ForgeCardsTest {
    @Test
    public void settingsAndOverlaysSurviveTheForgeWireFormat() {
        var icon = new ResourceLocation("minecraft", "stone");
        var settings = new Schema(List.of(
            new Schema.Setting.Flag("enabled", "", icon, true),
            new Schema.Setting.Count("limit", "", icon, 1, 10, 3),
            new Schema.Setting.Choice("kind", "", icon, List.of(icon), icon),
            Schema.Setting.Items.one("input", "", icon)));
        var card = new Card(List.of(new Card.Element.Lines()), SchemaCards.elements(settings),
            List.of(new Card.Overlay.Range("limit"), new Card.Overlay.Path("route")),
            new Card.Places(Optional.of(new Vec3(1.25, -2.0, 3.5)), Optional.empty()));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CardCodec.write(buffer, card);
            Card decoded = CardCodec.read(buffer);
            assertEquals(card, decoded);
            assertEquals(0, buffer.readableBytes());
            assertEquals(1, decoded.elements(Card.Side.BUILD, Card.Face.INFO).size());
            assertEquals(4, decoded.elements(Card.Side.CONTROL, Card.Face.CONTROL).size());
        } finally {
            buffer.release();
        }
    }
}
