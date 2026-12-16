package io.github.izakyl.folkways.talk.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import io.github.izakyl.folkways.talk.TalkPacket;
import io.github.izakyl.folkways.talk.Topics;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.jpi.ai.CancellationToken;
import io.github.izakyl.jpi.ai.StreamOptions;
import io.github.izakyl.jpi.mc.JpiMini;
import io.github.izakyl.jpi.profile.Profile;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("folkways_talk")
@PrefixGameTestTemplate(false)
public final class TalkAiGameTests {

    private TalkAiGameTests() {
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = AsyncWait.TIMEOUT_TICKS)
    public static void fakeProviderReceivesFactsAndReturnsValidatedLines(GameTestHelper helper) throws IOException {
        fakeProvider(helper, false);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = AsyncWait.TIMEOUT_TICKS)
    public static void fakeProviderGeneratesMonologue(GameTestHelper helper) throws IOException {
        fakeProvider(helper, true);
    }

    private static void fakeProvider(GameTestHelper helper, boolean monologue) throws IOException {
        UUID first = UUID.randomUUID();
        UUID second = monologue ? first : UUID.randomUUID();
        AtomicReference<String> body = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                JsonObject reply = new JsonObject();
                reply.addProperty("content", "{\"lines\":[{\"speaker\":\"" + first
                    + "\",\"text\":\"Hello neighbour.\"}" + (monologue ? "" : ",{\"speaker\":\"" + second
                    + "\",\"text\":\"Good to see you.\"}") + "]}");
                String stream = "data: {\"choices\":[{\"index\":0,\"delta\":" + reply
                    + ",\"finish_reason\":null}]}\n\n"
                    + "data: {\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n"
                    + "data: [DONE]\n\n";
                exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().write(stream.getBytes(StandardCharsets.UTF_8));
            }
        });
        server.start();
        var firstSnapshot = snapshot(first, "Alice");
        var secondSnapshot = snapshot(second, "Bob");
        var packet = new TalkPacket(UUID.randomUUID(), 400,
            new TalkPacket.Speaker(first, 1, new Topics.Topic("housing", false), Optional.of(firstSnapshot),
                Optional.of(new TalkPacket.PersonaContext(net.minecraft.resources.ResourceLocation.parse("test:persona"), "Quiet voice"))),
            new TalkPacket.Speaker(second, 2, new Topics.Topic("food", true), Optional.of(secondSnapshot)), "",
            monologue ? Optional.of(new Residents.Reason("housing", -5)) : Optional.empty());
        var input = TalkPrompt.input(packet, "en_us");
        helper.assertValueEqual(input.get("mode").getAsString(), monologue ? "monologue" : "dialogue", "mode");
        helper.assertTrue(input.getAsJsonArray("residents").size() == (monologue ? 1 : 2), "resident count");
        helper.assertTrue(input.getAsJsonArray("residents").get(0).getAsJsonObject()
            .getAsJsonObject("additional_persona").get("description").getAsString().equals("Quiet voice"), "persona");
        helper.assertTrue(input.has("trigger") == monologue, "trigger");
        var topic = input.getAsJsonObject("topic");
        helper.assertTrue(topic.has("angle"), "voice angle");
        if (monologue) {
            helper.assertTrue(topic.has("about") && !topic.has("subject"), "monologue topic");
        } else {
            assertGroundedSubject(helper, input);
        }
        var profile = new Profile("talk-test", "openai-compatible", "",
            "http://127.0.0.1:" + server.getAddress().getPort() + "/v1", "test-model", false);
        var runtime = TalkModels.create(profile, new CancellationToken());
        var options = StreamOptions.builder().apiKey("secret-test-key").maxTokens(300).maxRetries(0)
            .requestTimeoutMs(15000).idleTimeoutMs(15000).build();
        var result = JpiMini.providers().stream(runtime.model(), TalkPrompt.create(TalkPrompt.input(packet, "en_us"),
            new JsonArray()), options).result();
        AsyncWait.succeedWhen(helper, result, () -> {
            var parsed = TalkOutput.parse(result.join().text(), first, second).orElseThrow();
            helper.assertTrue(parsed.getFirst().text().equals("Hello neighbour."), "model line accepted");
            helper.assertTrue(parsed.size() == (monologue ? 1 : 2), "line count");
            String request = body.get();
            helper.assertTrue(request.contains(first.toString()) && request.contains(second.toString()),
                "request includes both residents");
            helper.assertTrue(request.contains("Do not invent concrete objects, foods, places, people, past events or bets"),
                "model is instructed not to invent concrete facts");
            helper.assertFalse(request.contains("secret-test-key"), "credential is absent from body");
            helper.assertTrue(TalkOutput.parse("not json", first, second).isEmpty(), "malformed output rejected");
            helper.assertTrue(JsonParser.parseString(request).isJsonObject(), "request is JSON");
        }, () -> server.stop(0));
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void requestBudgetAndOutputValidation(GameTestHelper helper) throws Exception {
        for (String provider : List.of("deepseek", "anthropic", "google", "openai", "openai-compatible")) {
            var profile = new Profile("talk-" + provider, provider, "", "", "test", true);
            var runtime = TalkModels.create(profile, new CancellationToken());
            helper.assertTrue(runtime.model().provider().equals(profile.provider())
                && runtime.model().baseUrl().equals(Profile.defaultBaseUrl(provider)), provider + " default endpoint");
            helper.assertTrue(runtime.options().maxTokens() == 300 && runtime.options().maxRetries() == 0
                && runtime.options().requestTimeoutMs() == 15000 && runtime.options().idleTimeoutMs() == 15000
                && runtime.options().apiKeyResolver() != null, "talk keeps its own budget and timeouts");
        }
        var custom = Profile.preset("custom").withBaseUrl("http://localhost:1234/v1")
            .withModel("test").withApi("openai-responses");
        helper.assertTrue(TalkModels.create(custom, new CancellationToken()).model().api().equals("openai-responses"),
            "talk respects the chosen protocol");
        var profiles = JpiMini.profiles();
        var chosen = Profile.preset("deepseek");
        var previous = profiles.selectedId(TalkModels.CONSUMER);
        try {
            profiles.select(TalkModels.CONSUMER, null);
            helper.assertTrue(TalkModels.selected().isEmpty(), "no chosen profile means templates only");
            profiles.put(chosen);
            profiles.select(TalkModels.CONSUMER, chosen.id());
            helper.assertTrue(TalkModels.selected().orElseThrow().id().equals(chosen.id()), "talk reads its choice");
            profiles.putApiKey(chosen.id(), "talk-key");
            var runtime = TalkModels.create(chosen, new CancellationToken());
            helper.assertTrue("talk-key".equals(runtime.options().apiKeyResolver().resolve(runtime.model())),
                "the chosen profile's key is used");
            var blank = Profile.preset("openai-compatible");
            profiles.put(blank);
            profiles.select(TalkModels.CONSUMER, blank.id());
            helper.assertTrue(TalkModels.selected().isEmpty(), "a profile without a model is not used");
            profiles.remove(blank.id());
            profiles.select(TalkModels.CONSUMER, chosen.id());
            profiles.remove(chosen.id());
            helper.assertTrue(TalkModels.selected().isEmpty() && profiles.apiKey(chosen.id()).isEmpty(),
                "a deleted profile is no longer chosen and its key is gone");
        } finally {
            profiles.remove(chosen.id());
            if (previous.isPresent() && profiles.get(previous.get()).isPresent()) {
                profiles.select(TalkModels.CONSUMER, previous.get());
            }
        }
        var budget = new TalkBudget();
        helper.assertFalse(budget.allows(false, true, 3), "opt-in is required");
        helper.assertFalse(budget.allows(true, false, 3), "both snapshots are required");
        budget.start();
        budget.start();
        helper.assertTrue(budget.allows(true, true, 3), "third request allowed");
        budget.start();
        helper.assertFalse(budget.allows(true, true, 3), "concurrency cap enforced");
        budget.finish();
        helper.assertTrue(budget.allows(true, true, 3), "completion frees a slot");
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        String valid = "{\"lines\":[{\"speaker\":\"" + first + "\",\"text\":\"§aHello\"},"
            + "{\"speaker\":\"" + second + "\",\"text\":\"Welcome\"}]}";
        helper.assertTrue(TalkOutput.parse(valid, first, second).orElseThrow().getFirst().text().equals("Hello"),
            "format codes removed");
        helper.assertTrue(TalkOutput.parse(valid.replace("\"lines\"", "lines"), first, second).isEmpty(),
            "non-JSON syntax rejected");
        helper.assertTrue(TalkOutput.parse(valid.replace(second.toString(), first.toString()), first, second)
            .isEmpty(), "speakers must alternate");
        String one = "{\"lines\":[{\"speaker\":\"" + first + "\",\"text\":\"§aHello\"}]}";
        helper.assertTrue(TalkOutput.parse(one, first, first).orElseThrow().getFirst().text().equals("Hello"),
            "one monologue line accepted");
        helper.assertTrue(TalkOutput.parse("{\"lines\":[]}", first, first).isEmpty(), "empty monologue rejected");
        helper.assertTrue(TalkOutput.parse(valid, first, first).isEmpty(), "two monologue lines rejected");
        helper.assertTrue(TalkOutput.parse(one.replace(first.toString(), second.toString()), first, first).isEmpty(),
            "wrong monologue speaker rejected");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void dialogueTopicsComeFromBothProfiles(GameTestHelper helper) {
        var first = new Residents.Snapshot(UUID.randomUUID(), Component.literal("Alice"), List.of(), 50,
            List.of(new Residents.Reason("housing", -5)),
            List.of(new Residents.Event("rested", 5, 100, Optional.of(Component.literal("Private room")))),
            Optional.of(ResourceLocation.parse("folkways_vanilla:working")), List.of(), List.of(),
            Optional.of(Component.literal("Orchard")), Optional.of(Component.literal("Alice's room")), 0,
            Optional.of(Component.literal("Harvesting")), List.of());
        var second = new Residents.Snapshot(UUID.randomUUID(), Component.literal("Bob"), List.of(), 50,
            List.of(), List.of(), Optional.of(ResourceLocation.parse("folkways_vanilla:eating")));
        Set<String> seen = new HashSet<>();
        for (long index = 0; index < 6; index++) {
            var packet = new TalkPacket(new UUID(0, index << 20), 400, speaker(first, 1), speaker(second, 2));
            var input = TalkPrompt.input(packet, "en_us");
            var topic = input.getAsJsonObject("topic");
            helper.assertValueEqual(topic, TalkPrompt.input(packet, "en_us").getAsJsonObject("topic"),
                "same session and profiles give the same topic");
            assertGroundedSubject(helper, input);
            var subject = topic.getAsJsonObject("subject");
            seen.add(subject.get("who").getAsString() + "/" + subject.get("about").getAsString());
            var profile = input.getAsJsonArray("residents").get(0).getAsJsonObject();
            helper.assertValueEqual(profile.get("bedroom").getAsString(), "Alice's room", "bedroom fact");
            helper.assertValueEqual(profile.getAsJsonArray("recent").get(0).getAsJsonObject().get("detail").getAsString(),
                "Private room", "memory detail");
        }
        for (String key : List.of("doing", "lastWork")) {
            helper.assertTrue(seen.contains(first.id() + "/" + key), "first speaker's " + key + " is eligible");
        }
        helper.assertTrue(seen.contains(second.id() + "/doing"), "partner's doing is eligible");
        helper.assertValueEqual(seen.size(), 3, "only work facts are eligible for fallback");
        var event = new ColonyTopics.Selected(ResourceLocation.parse("test:harvest"),
            new ColonyTopics.Content(ColonyTopics.ContentType.ITEM, ResourceLocation.parse("minecraft:wheat"), 20),
            Optional.of(Component.literal("Field")), "earlier today", true);
        var withEvent = new TalkPacket(UUID.randomUUID(), 400, speaker(first, 1), speaker(second, 2), "",
            Optional.empty(), List.of(event, event));
        var eventTopic = TalkPrompt.input(withEvent, "en_us").getAsJsonObject("topic");
        helper.assertValueEqual(eventTopic.getAsJsonObject("subject").get("kind").getAsString(), "test:harvest",
            "colony event is the subject");
        helper.assertValueEqual(eventTopic.getAsJsonArray("alternates").size(), 1, "alternate context");
        var emptyFirst = new Residents.Snapshot(first.id(), first.name(), List.of(), 50, List.of(), List.of(), Optional.empty());
        var emptySecond = new Residents.Snapshot(second.id(), second.name(), List.of(), 50, List.of(), List.of(), Optional.empty());
        var empty = new TalkPacket(new UUID(0, 0), 400, speaker(emptyFirst, 1), speaker(emptySecond, 2));
        helper.assertValueEqual(TalkPrompt.input(empty, "en_us").getAsJsonObject("topic").get("subject").getAsString(),
            "what they are doing or what is around them", "no-fact fallback");
        helper.succeed();
    }

    private static TalkPacket.Speaker speaker(Residents.Snapshot snapshot, int entityId) {
        return new TalkPacket.Speaker(snapshot.id(), entityId, new Topics.Topic("smalltalk", true), Optional.of(snapshot));
    }

    private static void assertGroundedSubject(GameTestHelper helper, JsonObject input) {
        var subject = input.getAsJsonObject("topic").getAsJsonObject("subject");
        String key = subject.get("about").getAsString();
        for (var element : input.getAsJsonArray("residents")) {
            var profile = element.getAsJsonObject();
            if (profile.get("id").equals(subject.get("who"))) {
                var value = profile.get(key);
                helper.assertTrue(value != null && (value.isJsonArray()
                    ? value.getAsJsonArray().contains(subject.get("fact")) : value.equals(subject.get("fact"))),
                    "subject matches a fact in the named speaker's profile");
                return;
            }
        }
        helper.assertTrue(false, "topic speaker must be in the input");
    }

    private static Residents.Snapshot snapshot(UUID id, String name) {
        return new Residents.Snapshot(id, Component.literal(name), List.of(), 50,
            List.of(new Residents.Reason("housing", -5)), List.of(), Optional.of(ResourceLocation.parse("folkways_vanilla:working")));
    }
}
