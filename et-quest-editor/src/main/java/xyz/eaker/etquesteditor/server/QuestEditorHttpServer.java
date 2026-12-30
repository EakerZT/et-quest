package xyz.eaker.etquesteditor.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.server.MinecraftServer;
import xyz.eaker.etquest.io.QuestGraphValidator;
import xyz.eaker.etquest.io.QuestManager;
import xyz.eaker.etquest.io.QuestPackLoader;
import xyz.eaker.etquest.io.QuestValidationResult;
import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.ChapterGroup;
import xyz.eaker.etquest.model.IconRef;
import xyz.eaker.etquest.model.PackConfig;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.model.RewardTable;
import xyz.eaker.etquest.progress.QuestProgressService;
import xyz.eaker.etquesteditor.ETQuestEditorMod;
import xyz.eaker.etquesteditor.bridge.IconAssetService;
import xyz.eaker.etquesteditor.bridge.MainThreadBridge;
import xyz.eaker.etquesteditor.bridge.RegistryQueryService;
import xyz.eaker.etquesteditor.layout.DagAutoLayout;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * Embedded localhost-only HTTP server for the Web Quest Editor and external AI Agents.
 * Enforces loopback binding (127.0.0.1), Host header verification, and random Session Token auth.
 */
public final class QuestEditorHttpServer {
    public static final int DEFAULT_PORT = 25880;

    private final MainThreadBridge bridge;
    private final IconAssetService iconAssets = new IconAssetService();
    private HttpServer server;
    private int boundPort = -1;

    public QuestEditorHttpServer(MainThreadBridge bridge) {
        this.bridge = bridge;
    }

    public synchronized void start(int preferredPort) throws IOException {
        if (server != null) {
            return;
        }
        InetAddress loopback = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        try {
            server = HttpServer.create(new InetSocketAddress(loopback, preferredPort), 0);
        } catch (IOException busy) {
            server = HttpServer.create(new InetSocketAddress(loopback, 0), 0);
        }
        boundPort = server.getAddress().getPort();
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());

        server.createContext("/api/", this::handleApi);
        server.createContext("/", this::handleStatic);
        server.start();
        ETQuestEditorMod.LOGGER.info("ET Quest Editor server started on http://127.0.0.1:{}", boundPort);
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
            boundPort = -1;
            ETQuestEditorMod.LOGGER.info("ET Quest Editor server stopped.");
        }
    }

    public boolean isRunning() {
        return server != null;
    }

    public int port() {
        return boundPort;
    }

    public String editorUrl() {
        return "http://127.0.0.1:" + boundPort + "/";
    }

    private void handleApi(HttpExchange exchange) throws IOException {
        try {
            if (!isLoopbackHost(exchange)) {
                sendError(exchange, 403, "FORBIDDEN_HOST", "Only localhost Host headers are permitted.");
                return;
            }
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                addCorsHeaders(exchange);
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            String method = exchange.getRequestMethod().toUpperCase();
            String path = exchange.getRequestURI().getPath();
            Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());

            if ("GET".equals(method) && "/api/meta/info".equals(path)) {
                handleMetaInfo(exchange);
            } else if ("GET".equals(method) && "/api/meta/schema".equals(path)) {
                sendJson(exchange, 200, RegistryQueryService.buildSchemaSummary());
            } else if ("GET".equals(method) && "/api/registry/items".equals(path)) {
                int limit = parseInt(query.get("limit"), 50);
                JsonObject res = bridge.callOnMainThread(() ->
                        RegistryQueryService.queryItems(query.get("q"), query.get("mod"), limit));
                sendJson(exchange, 200, res);
            } else if ("GET".equals(method) && "/api/registry/fluids".equals(path)) {
                int limit = parseInt(query.get("limit"), 50);
                JsonObject res = bridge.callOnMainThread(() ->
                        RegistryQueryService.queryFluids(query.get("q"), limit));
                sendJson(exchange, 200, res);
            } else if ("GET".equals(method) && "/api/registry/entities".equals(path)) {
                int limit = parseInt(query.get("limit"), 50);
                JsonObject res = bridge.callOnMainThread(() ->
                        RegistryQueryService.queryEntities(query.get("q"), limit));
                sendJson(exchange, 200, res);
            } else if ("GET".equals(method) && "/api/registry/tags".equals(path)) {
                int limit = parseInt(query.get("limit"), 100);
                JsonObject res = bridge.callOnMainThread(() ->
                        RegistryQueryService.queryTags(query.get("type"), query.get("q"), limit));
                sendJson(exchange, 200, res);
            } else if ("GET".equals(method) && "/api/player/inventory".equals(path)) {
                JsonObject res = bridge.callOnMainThread(() ->
                        RegistryQueryService.queryPlayerInventory(bridge.server()));
                sendJson(exchange, 200, res);
            } else if ("GET".equals(method) && path.startsWith("/api/assets/icon/")) {
                handleIconAsset(exchange, path, query);
            } else if ("GET".equals(method) && "/api/lang".equals(path)) {
                handleGetLang(exchange);
            } else if ("PUT".equals(method) && path.startsWith("/api/lang/")) {
                handlePutLang(exchange, path);
            } else if ("GET".equals(method) && "/api/pack".equals(path)) {
                handleGetPack(exchange);
            } else if ("GET".equals(method) && "/api/quests".equals(path)) {
                handleGetAllQuests(exchange);
            } else if ("PUT".equals(method) && "/api/pack".equals(path)) {
                handlePutPack(exchange);
            } else if (path.startsWith("/api/chapters/")) {
                handleChapterRoutes(exchange, method, path);
            } else if ("POST".equals(method) && "/api/batch".equals(path)) {
                handleBatch(exchange);
            } else if ("POST".equals(method) && "/api/validate".equals(path)) {
                handleValidate(exchange);
            } else if ("POST".equals(method) && "/api/reload".equals(path)) {
                handleReload(exchange);
            } else {
                sendError(exchange, 404, "NOT_FOUND", "Unknown API route: " + method + " " + path);
            }
        } catch (IllegalArgumentException badReq) {
            sendError(exchange, 400, "BAD_REQUEST", badReq.getMessage());
        } catch (Exception e) {
            ETQuestEditorMod.LOGGER.error("Unhandled editor API error", e);
            sendError(exchange, 500, "INTERNAL_ERROR", e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        } finally {
            exchange.close();
        }
    }

    private void handleIconAsset(HttpExchange exchange, String path, Map<String, String> query) throws IOException {
        // /api/assets/icon/item/<ns>/<path>[?components=<json>] or /api/assets/icon/fluid/<ns>/<path>
        String rest = path.substring("/api/assets/icon/".length());
        String[] parts = rest.split("/", 3);
        if (parts.length < 3) {
            sendError(exchange, 400, "INVALID_ICON_PATH", "Expected /api/assets/icon/{item|fluid}/{namespace}/{path}");
            return;
        }
        String kind = parts[0];
        String ns = decodeSegment(parts[1]);
        String assetPath = decodeSegment(parts[2]);
        if (ns.contains("..") || assetPath.contains("..")) {
            sendError(exchange, 400, "INVALID_ICON_PATH", "Invalid icon path");
            return;
        }

        String componentsJson = query.get("components");
        String etag = "\"g" + iconAssets.cacheGeneration() + "\"";
        String ifNoneMatch = exchange.getRequestHeaders().getFirst("If-None-Match");
        if (etag.equals(ifNoneMatch)) {
            exchange.getResponseHeaders().set("ETag", etag);
            exchange.getResponseHeaders().set("Cache-Control", "public, max-age=60");
            exchange.sendResponseHeaders(304, -1);
            return;
        }

        MinecraftServer srv = bridge.server();
        var registries = srv != null ? srv.registryAccess() : QuestManager.getInstance().registries();
        byte[] png = "fluid".equals(kind)
                ? iconAssets.resolveFluidIcon(ns, assetPath, componentsJson, registries)
                : iconAssets.resolveItemIcon(ns, assetPath, componentsJson, registries);
        if (png == null || png.length == 0) {
            exchange.sendResponseHeaders(404, -1);
            return;
        }
        exchange.getResponseHeaders().set("Content-Type", "image/png");
        exchange.getResponseHeaders().set("ETag", etag);
        exchange.getResponseHeaders().set("Cache-Control", "public, max-age=60");
        exchange.sendResponseHeaders(200, png.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(png);
        }
    }

    private void handleGetLang(HttpExchange exchange) throws IOException {
        Path langDir = QuestManager.getInstance().getQuestRootDir().resolve("lang");
        Files.createDirectories(langDir);
        JsonObject entries = new JsonObject();
        List<String> locales = new ArrayList<>(List.of("zh_cn", "en_us"));
        for (Path file : QuestPackLoader.listJsonFiles(langDir)) {
            String name = file.getFileName().toString();
            String locale = name.substring(0, name.length() - ".json".length());
            if (!locales.contains(locale)) {
                locales.add(locale);
            }
        }
        for (String locale : locales) {
            Path file = langDir.resolve(locale + ".json");
            if (Files.exists(file)) {
                String raw = Files.readString(file, StandardCharsets.UTF_8);
                JsonElement parsed = JsonParser.parseString(raw);
                entries.add(locale, parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject());
            } else {
                entries.add(locale, new JsonObject());
            }
        }
        JsonObject out = new JsonObject();
        JsonArray localeArr = new JsonArray();
        locales.forEach(localeArr::add);
        out.add("locales", localeArr);
        out.add("entries", entries);
        sendJson(exchange, 200, out);
    }

    private void handlePutLang(HttpExchange exchange, String path) throws IOException {
        String locale = decodeSegment(path.substring("/api/lang/".length()));
        validateSafeFileId(locale);
        JsonElement body = readJsonBody(exchange);
        if (!body.isJsonObject()) {
            sendError(exchange, 400, "INVALID_LANG_JSON", "Lang payload must be a JSON object of key -> string.");
            return;
        }
        Path langFile = QuestManager.getInstance().getQuestRootDir().resolve("lang").resolve(locale + ".json");
        Files.createDirectories(langFile.getParent());
        Files.writeString(langFile, QuestPackLoader.GSON.toJson(body.getAsJsonObject()) + "\n", StandardCharsets.UTF_8);
        QuestPackLoader.LoadOutcome outcome = reloadAndBroadcast();
        JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        out.addProperty("locale", locale);
        out.addProperty("pack_hash", outcome.snapshot().packHash());
        sendJson(exchange, 200, out);
    }

    private void handleMetaInfo(HttpExchange exchange) throws IOException {
        QuestManager qm = QuestManager.getInstance();
        JsonObject obj = new JsonObject();
        obj.addProperty("mod_id", ETQuestEditorMod.MOD_ID);
        obj.addProperty("minecraft_version", "26.1.2");
        obj.addProperty("quest_root", qm.getQuestRootDir().toAbsolutePath().toString());
        obj.addProperty("pack_hash", qm.snapshot().packHash());
        obj.addProperty("chapter_count", qm.snapshot().chapters().size());
        obj.addProperty("quest_count", qm.snapshot().questsById().size());
        sendJson(exchange, 200, obj);
    }

    private void handleGetPack(HttpExchange exchange) throws IOException {
        QuestPackSnapshot snapshot = QuestManager.getInstance().snapshot();
        var ops = QuestPackLoader.jsonOps(QuestManager.getInstance().registries());
        JsonObject out = new JsonObject();
        out.add("config", PackConfig.CODEC.encodeStart(ops, snapshot.config()).getOrThrow());
        out.add("chapter_groups", ChapterGroup.CODEC.listOf().encodeStart(ops, snapshot.chapterGroups()).getOrThrow());
        out.add("reward_tables", RewardTable.CODEC.listOf().encodeStart(ops, snapshot.rewardTables()).getOrThrow());

        JsonArray chapterSummaries = new JsonArray();
        for (Chapter ch : snapshot.chapters()) {
            JsonObject c = new JsonObject();
            c.addProperty("id", ch.id());
            c.addProperty("group", ch.group());
            c.addProperty("order_index", ch.orderIndex());
            c.addProperty("title", ch.title().raw() != null && !ch.title().raw().isEmpty()
                    ? ch.title().raw()
                    : ch.title().toComponent().getString());
            c.addProperty("quest_count", ch.quests().size());
            chapterSummaries.add(c);
        }
        out.add("chapters", chapterSummaries);
        out.addProperty("pack_hash", snapshot.packHash());
        sendJson(exchange, 200, out);
    }

    private void handleGetAllQuests(HttpExchange exchange) throws IOException {
        QuestPackSnapshot snapshot = QuestManager.getInstance().snapshot();
        var ops = QuestPackLoader.jsonOps(QuestManager.getInstance().registries());
        JsonArray arr = new JsonArray();
        for (Chapter ch : snapshot.chapters()) {
            String chTitle = ch.title().raw();
            for (Quest q : ch.quests()) {
                JsonObject obj = new JsonObject();
                obj.addProperty("id", q.id());
                obj.addProperty("chapter_id", ch.id());
                obj.addProperty("chapter_title", chTitle);
                obj.addProperty("title", q.title().raw());
                if (!q.icon().isEmpty()) {
                    IconRef.CODEC.encodeStart(ops, q.icon()).result().ifPresent(el -> obj.add("icon", el));
                }
                arr.add(obj);
            }
        }
        JsonObject out = new JsonObject();
        out.add("quests", arr);
        sendJson(exchange, 200, out);
    }

    private void handlePutPack(HttpExchange exchange) throws IOException {
        JsonObject body = readJsonBody(exchange).getAsJsonObject();
        Path root = QuestManager.getInstance().getQuestRootDir();
        var registries = QuestManager.getInstance().registries();
        var ops = QuestPackLoader.jsonOps(registries);
        if (body.has("config")) {
            PackConfig cfg = PackConfig.CODEC.parse(ops, body.get("config")).getOrThrow();
            QuestPackLoader.writeJson(root.resolve("pack.json"), PackConfig.CODEC, cfg, registries);
        }
        if (body.has("chapter_groups")) {
            List<ChapterGroup> groups = ChapterGroup.CODEC.listOf().parse(ops, body.get("chapter_groups")).getOrThrow();
            QuestPackLoader.writeJson(root.resolve("chapter_groups.json"), ChapterGroup.File.CODEC, new ChapterGroup.File(groups), registries);
        }
        if (body.has("reward_tables")) {
            List<RewardTable> tables = RewardTable.CODEC.listOf().parse(ops, body.get("reward_tables")).getOrThrow();
            for (RewardTable table : tables) {
                validateSafeFileId(table.id());
                QuestPackLoader.writeJson(root.resolve("reward_tables").resolve(table.id() + ".json"), RewardTable.CODEC, table, registries);
            }
        }
        QuestPackLoader.LoadOutcome outcome = reloadAndBroadcast();
        sendJson(exchange, 200, buildValidationJson(outcome.validation(), outcome.snapshot().packHash()));
    }

    private void handleChapterRoutes(HttpExchange exchange, String method, String path) throws IOException {
        String remainder = path.substring("/api/chapters/".length());
        if ("POST".equals(method) && remainder.endsWith("/auto-layout")) {
            String chapterId = decodeSegment(remainder.substring(0, remainder.length() - "/auto-layout".length()));
            validateSafeFileId(chapterId);
            QuestPackSnapshot snapshot = QuestManager.getInstance().snapshot();
            Chapter chapter = snapshot.findChapter(chapterId).orElse(null);
            if (chapter == null) {
                sendError(exchange, 404, "CHAPTER_NOT_FOUND", "Chapter not found: " + chapterId);
                return;
            }
            double spacingX = 2.5;
            double spacingY = 1.8;
            String rawBody = readRawBody(exchange);
            if (!rawBody.isBlank()) {
                JsonObject opts = JsonParser.parseString(rawBody).getAsJsonObject();
                if (opts.has("spacing_x")) spacingX = opts.get("spacing_x").getAsDouble();
                if (opts.has("spacing_y")) spacingY = opts.get("spacing_y").getAsDouble();
            }
            Chapter laidOut = DagAutoLayout.apply(chapter, spacingX, spacingY);
            Path chapterFile = QuestManager.getInstance().getQuestRootDir().resolve("chapters").resolve(chapterId + ".json");
            var registries = QuestManager.getInstance().registries();
            QuestPackLoader.writeJson(chapterFile, Chapter.CODEC, laidOut, registries);
            reloadAndBroadcast();
            sendJson(exchange, 200, Chapter.CODEC.encodeStart(QuestPackLoader.jsonOps(registries), laidOut).getOrThrow());
            return;
        }

        String chapterId = decodeSegment(remainder);
        validateSafeFileId(chapterId);
        Path chapterFile = QuestManager.getInstance().getQuestRootDir().resolve("chapters").resolve(chapterId + ".json");
        var registries = QuestManager.getInstance().registries();
        var ops = QuestPackLoader.jsonOps(registries);

        if ("GET".equals(method)) {
            Chapter chapter = QuestManager.getInstance().snapshot().findChapter(chapterId).orElse(null);
            if (chapter == null) {
                sendError(exchange, 404, "CHAPTER_NOT_FOUND", "Chapter not found: " + chapterId);
                return;
            }
            sendJson(exchange, 200, Chapter.CODEC.encodeStart(ops, chapter).getOrThrow());
        } else if ("PUT".equals(method)) {
            JsonElement body = readJsonBody(exchange);
            Chapter chapter = Chapter.CODEC.parse(ops, body).getOrThrow();
            if (!chapter.id().equals(chapterId)) {
                sendError(exchange, 400, "ID_MISMATCH", "Path chapterId '" + chapterId + "' != body id '" + chapter.id() + "'");
                return;
            }
            // Pre-validate against current pack before writing to disk
            QuestPackSnapshot current = QuestManager.getInstance().snapshot();
            List<Chapter> candidateChapters = new ArrayList<>();
            boolean replaced = false;
            for (Chapter existing : current.chapters()) {
                if (existing.id().equals(chapterId)) {
                    candidateChapters.add(chapter);
                    replaced = true;
                } else {
                    candidateChapters.add(existing);
                }
            }
            if (!replaced) {
                candidateChapters.add(chapter);
            }
            QuestValidationResult validation = QuestGraphValidator.validate(
                    current.chapterGroups(), current.rewardTables(), candidateChapters);
            if (validation.hasErrors()) {
                sendJson(exchange, 422, buildValidationJson(validation, current.packHash()));
                return;
            }
            QuestPackLoader.writeJson(chapterFile, Chapter.CODEC, chapter, registries);
            QuestPackLoader.LoadOutcome outcome = reloadAndBroadcast();
            sendJson(exchange, 200, buildValidationJson(outcome.validation(), outcome.snapshot().packHash()));
        } else if ("DELETE".equals(method)) {
            if (!Files.deleteIfExists(chapterFile)) {
                sendError(exchange, 404, "CHAPTER_NOT_FOUND", "Chapter file does not exist: " + chapterId);
                return;
            }
            QuestPackLoader.LoadOutcome outcome = reloadAndBroadcast();
            sendJson(exchange, 200, buildValidationJson(outcome.validation(), outcome.snapshot().packHash()));
        } else {
            sendError(exchange, 405, "METHOD_NOT_ALLOWED", "Unsupported method for chapter route: " + method);
        }
    }

    /**
     * Atomic batch authoring endpoint for AI Agents: validates the entire resulting pack in memory
     * before touching disk. Any validation error rolls back without modifying any files.
     */
    private void handleBatch(HttpExchange exchange) throws IOException {
        JsonObject body = readJsonBody(exchange).getAsJsonObject();
        JsonArray ops = body.getAsJsonArray("operations");
        if (ops == null || ops.isEmpty()) {
            sendError(exchange, 400, "EMPTY_BATCH", "Batch requires a non-empty 'operations' array.");
            return;
        }

        QuestPackSnapshot current = QuestManager.getInstance().snapshot();
        PackConfig nextConfig = current.config();
        List<ChapterGroup> nextGroups = new ArrayList<>(current.chapterGroups());
        Map<String, RewardTable> nextTables = new LinkedHashMap<>();
        current.rewardTables().forEach(t -> nextTables.put(t.id(), t));
        Map<String, Chapter> nextChapters = new LinkedHashMap<>();
        current.chapters().forEach(c -> nextChapters.put(c.id(), c));

        List<String> deletedChapters = new ArrayList<>();
        List<String> deletedTables = new ArrayList<>();

        for (JsonElement elem : ops) {
            JsonObject op = elem.getAsJsonObject();
            String type = op.get("op").getAsString();
            switch (type) {
                case "update_config" -> nextConfig = PackConfig.CODEC.parse(JsonOps.INSTANCE, op.get("config")).getOrThrow();
                case "set_chapter_groups" -> nextGroups = new ArrayList<>(
                        ChapterGroup.CODEC.listOf().parse(JsonOps.INSTANCE, op.get("groups")).getOrThrow());
                case "upsert_reward_table" -> {
                    RewardTable table = RewardTable.CODEC.parse(JsonOps.INSTANCE, op.get("table")).getOrThrow();
                    validateSafeFileId(table.id());
                    nextTables.put(table.id(), table);
                    deletedTables.remove(table.id());
                }
                case "delete_reward_table" -> {
                    String id = op.get("id").getAsString();
                    validateSafeFileId(id);
                    nextTables.remove(id);
                    deletedTables.add(id);
                }
                case "upsert_chapter" -> {
                    Chapter ch = Chapter.CODEC.parse(JsonOps.INSTANCE, op.get("chapter")).getOrThrow();
                    validateSafeFileId(ch.id());
                    nextChapters.put(ch.id(), ch);
                    deletedChapters.remove(ch.id());
                }
                case "delete_chapter" -> {
                    String id = op.get("id").getAsString();
                    validateSafeFileId(id);
                    nextChapters.remove(id);
                    deletedChapters.add(id);
                }
                default -> throw new IllegalArgumentException("Unknown batch op: " + type);
            }
        }

        QuestValidationResult validation = QuestGraphValidator.validate(
                nextGroups, List.copyOf(nextTables.values()), List.copyOf(nextChapters.values()));
        if (validation.hasErrors()) {
            sendJson(exchange, 422, buildValidationJson(validation, current.packHash()));
            return;
        }

        // All validations passed -> commit to disk
        Path root = QuestManager.getInstance().getQuestRootDir();
        var registries = QuestManager.getInstance().registries();
        QuestPackLoader.writeJson(root.resolve("pack.json"), PackConfig.CODEC, nextConfig, registries);
        QuestPackLoader.writeJson(root.resolve("chapter_groups.json"), ChapterGroup.File.CODEC, new ChapterGroup.File(nextGroups), registries);
        for (String del : deletedTables) {
            Files.deleteIfExists(root.resolve("reward_tables").resolve(del + ".json"));
        }
        for (RewardTable t : nextTables.values()) {
            QuestPackLoader.writeJson(root.resolve("reward_tables").resolve(t.id() + ".json"), RewardTable.CODEC, t, registries);
        }
        for (String del : deletedChapters) {
            Files.deleteIfExists(root.resolve("chapters").resolve(del + ".json"));
        }
        for (Chapter ch : nextChapters.values()) {
            QuestPackLoader.writeJson(root.resolve("chapters").resolve(ch.id() + ".json"), Chapter.CODEC, ch, registries);
        }

        QuestPackLoader.LoadOutcome outcome = reloadAndBroadcast();
        sendJson(exchange, 200, buildValidationJson(outcome.validation(), outcome.snapshot().packHash()));
    }

    private void handleValidate(HttpExchange exchange) throws IOException {
        QuestPackSnapshot snapshot = QuestManager.getInstance().snapshot();
        QuestValidationResult result = QuestGraphValidator.validate(snapshot);
        sendJson(exchange, 200, buildValidationJson(result, snapshot.packHash()));
    }

    private void handleReload(HttpExchange exchange) throws IOException {
        QuestPackLoader.LoadOutcome outcome = reloadAndBroadcast();
        sendJson(exchange, 200, buildValidationJson(outcome.validation(), outcome.snapshot().packHash()));
    }

    private QuestPackLoader.LoadOutcome reloadAndBroadcast() {
        return bridge.callOnMainThread(() -> {
            QuestPackLoader.LoadOutcome outcome = QuestManager.getInstance().reloadFromDisk();
            MinecraftServer srv = bridge.server();
            if (srv != null) {
                QuestProgressService.getInstance().broadcastQuestPack(srv);
            }
            return outcome;
        });
    }

    private void handleStatic(HttpExchange exchange) throws IOException {
        try {
            if (!isLoopbackHost(exchange)) {
                sendError(exchange, 403, "FORBIDDEN_HOST", "Only localhost Host headers are permitted.");
                return;
            }
            String reqPath = exchange.getRequestURI().getPath();
            if (reqPath == null || reqPath.equals("/")) {
                reqPath = "/index.html";
            }
            if (reqPath.contains("..")) {
                sendError(exchange, 400, "INVALID_PATH", "Path traversal not allowed.");
                return;
            }
            String resourcePath = "web" + reqPath;
            try (InputStream is = QuestEditorHttpServer.class.getClassLoader().getResourceAsStream(resourcePath)) {
                if (is == null) {
                    sendError(exchange, 404, "NOT_FOUND", "Static resource not found: " + reqPath);
                    return;
                }
                byte[] bytes = is.readAllBytes();
                exchange.getResponseHeaders().set("Content-Type", contentTypeFor(reqPath));
                if (reqPath.endsWith(".html")) {
                    exchange.getResponseHeaders().set("Cache-Control", "no-store");
                }
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
        } finally {
            exchange.close();
        }
    }

    private static boolean isLoopbackHost(HttpExchange exchange) {
        String host = exchange.getRequestHeaders().getFirst("Host");
        if (host == null) {
            return true;
        }
        String bare = host.startsWith("[")
                ? host.substring(0, host.indexOf(']') + 1)
                : (host.contains(":") ? host.substring(0, host.indexOf(':')) : host);
        return "127.0.0.1".equals(bare) || "localhost".equalsIgnoreCase(bare) || "[::1]".equals(bare);
    }

    private static void addCorsHeaders(HttpExchange exchange) {
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "http://127.0.0.1");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Authorization, Content-Type");
    }

    private static void sendJson(HttpExchange exchange, int status, JsonElement body) throws IOException {
        byte[] bytes = QuestPackLoader.GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        addCorsHeaders(exchange);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void sendError(HttpExchange exchange, int status, String code, String message) throws IOException {
        JsonObject err = new JsonObject();
        err.addProperty("error", code);
        err.addProperty("message", message);
        sendJson(exchange, status, err);
    }

    private static JsonObject buildValidationJson(QuestValidationResult validation, String packHash) {
        JsonObject out = new JsonObject();
        out.addProperty("ok", !validation.hasErrors());
        out.addProperty("pack_hash", packHash);
        JsonArray arr = new JsonArray();
        for (QuestValidationResult.Issue issue : validation.issues()) {
            JsonObject i = new JsonObject();
            i.addProperty("severity", issue.severity().name());
            i.addProperty("code", issue.code());
            i.addProperty("target_id", issue.targetId());
            i.addProperty("message", issue.message());
            arr.add(i);
        }
        out.add("issues", arr);
        return out;
    }

    private static String readRawBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static JsonElement readJsonBody(HttpExchange exchange) throws IOException {
        String raw = readRawBody(exchange);
        if (raw.isBlank()) {
            throw new IllegalArgumentException("Request body must not be empty.");
        }
        return JsonParser.parseString(raw);
    }

    private static void validateSafeFileId(String id) {
        if (id == null || id.isBlank() || id.contains("..") || id.contains("/") || id.contains("\\")
                || !QuestGraphValidator.VALID_ID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid file id: " + id);
        }
    }

    private static String decodeSegment(String s) {
        return URLDecoder.decode(s, StandardCharsets.UTF_8);
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return map;
        }
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                map.put(decodeSegment(pair.substring(0, eq)), decodeSegment(pair.substring(eq + 1)));
            }
        }
        return map;
    }

    private static int parseInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String contentTypeFor(String path) {
        if (path.endsWith(".html")) return "text/html; charset=utf-8";
        if (path.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (path.endsWith(".css")) return "text/css; charset=utf-8";
        if (path.endsWith(".json")) return "application/json; charset=utf-8";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".png")) return "image/png";
        return "application/octet-stream";
    }
}
