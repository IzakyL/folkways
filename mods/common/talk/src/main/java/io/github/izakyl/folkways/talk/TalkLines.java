package io.github.izakyl.folkways.talk;

import io.github.izakyl.folkways.core.base.PlatformIds;
public final class TalkLines {

    public record Line(TalkPacket.Speaker speaker, String key) {
    }

    private TalkLines() {
    }

    public static Line line(TalkPacket packet, int index) {
        TalkPacket.Speaker speaker = index == 0 || index == 3 ? packet.first() : packet.second();
        TalkPacket.Speaker subject = index < 2 ? packet.first() : packet.second();
        if (packet.interaction().equals("deep_talk") || packet.interaction().equals("slight")
                || packet.interaction().equals("chitchat")) {
            return new Line(speaker, "folkways.talk.interaction." + packet.interaction() + "." + (index + 1));
        }
        String sign = subject.topic().positive() ? "positive" : "negative";
        int variant = Topics.variant(packet.session(), index) + 1;
        String key = index % 2 == 0
            ? "folkways.talk.topic." + subject.topic().key() + "." + sign + "." + variant
            : "folkways.talk.reply." + sign + "." + variant;
        if (index % 2 == 1 && speaker.snapshot().isPresent()) {
            var persona = speaker.snapshot().get().persona();
            for (String trait : java.util.List.of("cheerful", "gloomy", "reserved", "chatty")) {
                if (persona.contains(PlatformIds.of("folkways_vanilla", trait))) {
                    key = "folkways.talk.persona." + trait + "." + sign;
                    break;
                }
            }
        }
        return new Line(speaker, key);
    }
}
