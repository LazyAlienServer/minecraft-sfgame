package com.sfgame.game;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.sfgame.SFGame;
import com.sfgame.data.MatchRules;
import com.sfgame.data.BlockAllowlist;
import com.sfgame.data.SFGameId;
import com.sfgame.data.SFGameSavedData;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * JSON-backed per-map rule profiles. Each map stores its rule document in
 * map.json; the document carries a parent map id or {@code base}.
 *
 * <p>The map-layout loader does not consult mode-level rule files.</p>
 */
public final class RuleConfigRegistry {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** Rule keys persisted as JSON but not exposed through the administrator catalog. */
    private static final Set<String> NON_CATALOG_RULES = Set.of("mapBlockAllowlist");

    private Path directory;
    private Path mapDirectory;
    private boolean mapLayout;
    private volatile Map<String, MapModeProfile> mapProfiles = Map.of();
    private volatile Map<String, MatchRules> mapBaseRules = Map.of();
    private volatile Map<String, Profile> profiles = Map.of();
    private volatile List<String> errors = List.of();

    public RuleConfigRegistry() {
        this.directory = null;
        this.mapDirectory = null;
        this.mapLayout = false;
    }

    RuleConfigRegistry(Path directory) {
        this.directory = directory;
        this.mapDirectory = null;
        this.mapLayout = false;
    }

    public synchronized void useConfigRoot(Path root) {
        directory = root.resolve("rules");
        mapDirectory = root.resolve(MapConfigRegistry.MAPS_DIRECTORY);
        mapLayout = true;
    }

    public synchronized List<String> reload(SFGameSavedData legacyData) {
        if (mapLayout) return reloadMapLayout(legacyData);
        List<String> problems = new ArrayList<>();
        if (directory == null) return List.of("SFGame rule config root is not initialized");
        // Reload each mode independently. One malformed mode file must not
        // make every otherwise valid profile unavailable to commands or the
        // administrator GUI. Existing valid profiles remain the last-known-
        // good value for a mode whose edited file fails validation.
        Map<String, Profile> loaded = new LinkedHashMap<>(profiles);
        try {
            Files.createDirectories(directory);
            for (GameModeDefinition mode : GameModeRegistry.all()) {
                Path path = path(mode.id());
                if (!Files.exists(path)) writeDocument(path, defaultDocument(mode.id(), legacyData.rules(mode.id())));
                try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    JsonElement parsed = JsonParser.parseReader(reader);
                    if (!parsed.isJsonObject()) throw new JsonParseException("root must be a JSON object");
                    Profile profile = parse(mode.id(), parsed.getAsJsonObject(), problems);
                    if (profile != null) loaded.put(mode.id(), profile);
                } catch (JsonParseException | IllegalStateException exception) {
                    problems.add(mode.id() + ": " + message(exception));
                }
            }
        } catch (IOException exception) {
            problems.add(message(exception));
            SFGame.LOGGER.error("Could not load rule profiles from {}", directory, exception);
        }
        profiles = Collections.unmodifiableMap(loaded);
        errors = List.copyOf(problems);
        return errors;
    }

    public MatchRules rules(String modeId, String mapId, MatchRules fallback) {
        if (mapLayout) {
            MapModeProfile profile = mapProfiles.get(modeId);
            if (profile == null) return fallback;
            return profile.effective().getOrDefault(normalizeMap(mapId), profile.base());
        }
        Profile profile = profiles.get(modeId);
        if (profile == null) return fallback;
        String normalized = normalizeMap(mapId);
        return profile.effective().getOrDefault(normalized, profile.base());
    }

    public synchronized void setInt(String modeId, String mapId, String key, int value) {
        mutateRule(modeId, mapId, key, value);
    }

    public synchronized void setBoolean(String modeId, String mapId, String key, boolean value) {
        mutateRule(modeId, mapId, key, value);
    }

    public synchronized void setDouble(String modeId, String mapId, String key, double value) {
        mutateRule(modeId, mapId, key, value);
    }

    public synchronized void setString(String modeId, String mapId, String key, String value) {
        mutateRule(modeId, mapId, key, value);
    }

    public synchronized void setStringSet(String modeId, String mapId, String key, Set<String> value) {
        mutateRule(modeId, mapId, key, BlockAllowlist.normalizeAll(value));
    }

    public synchronized void resetMap(String modeId, String mapId) {
        if (mapLayout) {
            mutateMap(modeId, mapId, document -> document.remove("rules"));
            return;
        }
        mutate(modeId, document -> {
            JsonObject maps = object(document, "maps", true);
            String normalized = normalizeMap(mapId);
            if (!maps.has(normalized) || !maps.get(normalized).isJsonObject()) return;
            JsonObject scope = maps.getAsJsonObject(normalized);
            scope.remove("rules");
            String parent = string(scope, "parent", "base");
            if (scope.size() == 0 || scope.size() == 1 && "base".equals(parent)) maps.remove(normalized);
        });
    }

    public synchronized void setParent(String modeId, String mapId, String parent) {
        setParents(modeId, mapId, parent == null ? List.of() : List.of(parent));
    }

    public synchronized void setParents(String modeId, String mapId, List<String> rawParents) {
        String normalizedMap = normalizeMap(mapId);
        List<String> raw = rawParents == null ? List.of() : rawParents;
        if (mapLayout) {
            List<MapParentRef> refs = new ArrayList<>();
            MapParentRef currentRef = new MapParentRef(modeId, normalizedMap);
            for (String value : raw) {
                MapParentRef ref = MapParentRef.parse(value, modeId);
                if (currentRef.equals(ref)) throw new IllegalArgumentException("A map cannot inherit itself");
                if (!refs.contains(ref)) refs.add(ref);
            }
            if (refs.isEmpty()) refs.add(new MapParentRef(modeId, "base"));
            for (MapParentRef ref : refs) {
                if (!mapScopeExists(ref)) {
                    throw new IllegalArgumentException("Unknown rule parent map: " + ref.canonical());
                }
            }
            List<String> problems = new ArrayList<>();
            MatchRules inherited = resolveInheritedRules(modeId, refs, mapProfiles, problems);
            if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("; ", problems));
            MatchRules current = rules(modeId, normalizedMap, new MatchRules(modeId));
            JsonObject overrides = ruleDiff(modeId, current, inherited);
            List<String> canonical = refs.stream().map(MapParentRef::canonical).toList();
            mutateMap(modeId, normalizedMap, document -> {
                putParents(document, canonical);
                document.add("rules", overrides);
            });
            return;
        }
        List<String> normalized = new ArrayList<>();
        for (String value : raw) {
            String candidate = value == null ? "base" : value.trim().toLowerCase(Locale.ROOT);
            if (!"base".equals(candidate) && !SFGameId.isValid(candidate)) {
                throw new IllegalArgumentException("Invalid rule parent: " + value);
            }
            if (normalizedMap.equals(candidate)) throw new IllegalArgumentException("A map cannot inherit itself");
            if (!normalized.contains(candidate)) normalized.add(candidate);
        }
        if (normalized.isEmpty()) normalized.add("base");
        mutate(modeId, document -> {
            JsonObject maps = object(document, "maps", true);
            for (String value : normalized) {
                if (!"base".equals(value) && !maps.has(value)) {
                    throw new IllegalArgumentException("Unknown rule parent map: " + value);
                }
            }
            JsonObject scope = scope(maps, normalizedMap);
            putParents(scope, normalized);
        });
    }

    public List<String> parents(String modeId, String mapId) {
        if (mapLayout) {
            MapModeProfile profile = mapProfiles.get(modeId);
            Scope scope = profile == null ? null : profile.scopes().get(normalizeMap(mapId));
            return scope == null ? List.of("base") : scope.parents();
        }
        Profile profile = profiles.get(modeId);
        Scope scope = profile == null ? null : profile.scopes().get(normalizeMap(mapId));
        return scope == null ? List.of("base") : scope.parents();
    }

    public String parent(String modeId, String mapId) {
        return String.join(", ", parents(modeId, mapId));
    }

    public List<String> referencesTo(String modeId, String mapId) {
        List<String> references = new ArrayList<>();
        if (mapLayout) {
            String target = new MapParentRef(modeId, mapId).canonical();
            for (Map.Entry<String, MapModeProfile> mode : mapProfiles.entrySet()) {
                for (Scope scope : mode.getValue().scopes().values()) {
                    if (scope.parents().contains(target)) references.add(mode.getKey() + "/" + scope.id());
                }
            }
            return List.copyOf(references);
        }
        String target = normalizeMap(mapId);
        for (Map.Entry<String, Profile> mode : profiles.entrySet()) {
            for (Scope scope : mode.getValue().scopes().values()) {
                if (scope.parents().contains(target)) references.add(mode.getKey() + "/" + scope.id());
            }
        }
        return List.copyOf(references);
    }


    public List<String> errors() { return errors; }
    public Path directory() { return mapLayout ? mapDirectory : directory; }

    private void mutateRule(String modeId, String mapId, String key, Object value) {
        if (!allowed(modeId).contains(key)) throw new IllegalArgumentException(key + " is not available in " + modeId + " mode");
        if (mapLayout) {
            mutateMap(modeId, mapId, document -> putRule(object(document, "rules", true), key, value));
            return;
        }
        mutate(modeId, document -> {
            JsonObject maps = object(document, "maps", true);
            JsonObject scope = scope(maps, normalizeMap(mapId));
            JsonObject rules = object(scope, "rules", true);
            if (value instanceof Boolean bool) rules.addProperty(key, bool);
            else if (value instanceof Integer integer) rules.addProperty(key, integer);
            else if (value instanceof Double decimal) rules.addProperty(key, decimal);
            else if (value instanceof String string) rules.addProperty(key, string);
            else if (value instanceof Set<?> values) {
                JsonArray array = new JsonArray();
                values.forEach(entry -> array.add(String.valueOf(entry)));
                rules.add(key, array);
            }
            else throw new IllegalArgumentException("Unsupported rule value for " + key);
        });
    }

    private void mutate(String modeId, java.util.function.Consumer<JsonObject> mutation) {
        Profile current = profiles.get(modeId);
        if (current == null) current = loadProfile(modeId);
        JsonObject candidate = current.document().deepCopy();
        mutation.accept(candidate);
        List<String> problems = new ArrayList<>();
        Profile rebuilt = parse(modeId, candidate, problems);
        if (!problems.isEmpty() || rebuilt == null) throw new IllegalArgumentException(String.join("; ", problems));
        try {
            writeDocument(path(modeId), candidate);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not save " + modeId + " rules: " + message(exception), exception);
        }
        Map<String, Profile> updated = new LinkedHashMap<>(profiles);
        updated.put(modeId, rebuilt);
        profiles = Collections.unmodifiableMap(updated);
        errors = List.of();
    }
    private List<String> reloadMapLayout(SFGameSavedData data) {
        List<String> problems = new ArrayList<>();
        if (mapDirectory == null) return List.of("SFGame map rule config root is not initialized");
        Map<String, MapModeProfile> loaded = new LinkedHashMap<>();
        try {
            Files.createDirectories(mapDirectory);
            for (GameModeDefinition mode : GameModeRegistry.all()) {
                String modeId = mode.id();
                ensureBaseRuleDocument(modeId);
                MatchRules base = readBaseRules(modeId, problems);
                Collection<com.sfgame.data.ArenaMap> knownMaps = data == null ? List.of() : data.maps(modeId);
                loaded.put(modeId, readMapMode(modeId, base, knownMaps, problems));
            }
            validateMapParents(loaded, problems);
            loaded = resolveMapProfiles(loaded, problems);
        } catch (IOException exception) {
            problems.add(message(exception));
            SFGame.LOGGER.error("Could not load map rule profiles from {}", mapDirectory, exception);
        }
        if (problems.isEmpty()) mapProfiles = Collections.unmodifiableMap(loaded);
        mapBaseRules = Collections.unmodifiableMap(loaded.entrySet().stream().collect(
                java.util.stream.Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().base(),
                        (left, right) -> left, LinkedHashMap::new)));
        errors = List.copyOf(problems);
        return errors;
    }

    private MapModeProfile readMapMode(String modeId, MatchRules base,
                                       Collection<com.sfgame.data.ArenaMap> knownMaps,
                                       List<String> problems) throws IOException {
        Path modeDirectory = mapDirectory.resolve(modeId);
        Files.createDirectories(modeDirectory);
        Set<String> ids = new LinkedHashSet<>();
        if (knownMaps != null) for (var map : knownMaps) if (map != null) ids.add(map.id());
        try (var paths = Files.list(modeDirectory)) {
            paths.filter(Files::isDirectory).map(path -> path.getFileName().toString().toLowerCase(Locale.ROOT))
                    .filter(id -> !"base".equals(id) && SFGameId.isValid(id)).forEach(ids::add);
        }
        if (ids.isEmpty()) ids.add("default");
        Map<String, Scope> scopes = new LinkedHashMap<>();
        for (String id : ids) {
            Path path = mapPath(modeId, id);
            JsonObject document = readMapDocument(path, modeId, id, problems);
            List<String> parents = readMapParents(document, modeId, id, problems);
            JsonObject overrides = readObjectAny(document, "rules", modeId + "/" + id + "/rules", problems);
            MatchRules validation = new MatchRules(modeId);
            apply(overrides, validation, modeId, modeId + "/" + id + "/rules", problems);
            scopes.put(id, new Scope(id, parents, overrides.deepCopy()));
        }
        return new MapModeProfile(base, Collections.unmodifiableMap(scopes), Map.of());
    }

    private void ensureBaseRuleDocument(String modeId) throws IOException {
        Path target = mapPath(modeId, "base");
        if (Files.exists(target)) return;
        JsonObject document = new JsonObject();
        document.add("rules", ruleObject(modeId, new MatchRules(modeId)));
        writeDocument(target, document);
    }

    private MatchRules readBaseRules(String modeId, List<String> problems) throws IOException {
        Path target = mapPath(modeId, "base");
        try (Reader reader = Files.newBufferedReader(target, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) throw new JsonParseException("root must be a JSON object");
            JsonObject rules = readObjectAny(parsed.getAsJsonObject(), "rules", modeId + "/base/rules", problems);
            MatchRules result = new MatchRules(modeId);
            apply(rules, result, modeId, modeId + "/base/rules", problems);
            return result;
        } catch (JsonParseException exception) {
            problems.add(modeId + "/base: " + message(exception));
            return new MatchRules(modeId);
        }
    }

    private JsonObject readMapDocument(Path path, String modeId, String mapId, List<String> problems) throws IOException {
        if (!Files.exists(path)) {
            JsonObject document = new JsonObject();
            document.addProperty("parent", new MapParentRef(modeId, "base").canonical());
            writeDocument(path, document);
            return document;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) throw new JsonParseException("root must be a JSON object");
            JsonObject document = parsed.getAsJsonObject();
            if (!hasParents(document)) {
                document.addProperty("parent", new MapParentRef(modeId, "base").canonical());
                writeDocument(path, document);
            }
            return document;
        } catch (JsonParseException exception) {
            problems.add(modeId + "/" + mapId + ": " + message(exception));
            return new JsonObject();
        }
    }

    private List<String> readMapParents(JsonObject document, String modeId, String mapId, List<String> problems) {
        String label = modeId + "/" + mapId;
        List<String> result = new ArrayList<>();
        List<String> rawParents = readParentStrings(document, label, problems);
        if (rawParents.isEmpty()) rawParents.add(modeId + "/base");
        String self = new MapParentRef(modeId, normalizeMap(mapId)).canonical();
        for (String value : rawParents) {
            try {
                String canonical = MapParentRef.parse(value, modeId).canonical();
                if (canonical.equals(self)) {
                    problems.add(label + ": a map cannot inherit itself");
                } else if (!result.contains(canonical)) {
                    result.add(canonical);
                }
            } catch (IllegalArgumentException exception) {
                problems.add(label + ": " + exception.getMessage());
            }
        }
        if (result.isEmpty()) result.add(modeId + "/base");
        return List.copyOf(result);
    }

    private static boolean hasParents(JsonObject document) {
        return document.has("parent") || document.has("Parent")
                || document.has("parents") || document.has("Parents");
    }

    private static List<String> readParentStrings(JsonObject document, String label, List<String> problems) {
        List<String> values = new ArrayList<>();
        boolean found = false;
        for (String key : List.of("parents", "Parents")) {
            if (!document.has(key)) continue;
            found = true;
            JsonElement element = document.get(key);
            if (element.isJsonArray()) {
                for (JsonElement entry : element.getAsJsonArray()) {
                    if (entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()) {
                        values.add(entry.getAsString());
                    } else {
                        problems.add(label + ": invalid parent entry " + entry);
                    }
                }
            } else if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                values.add(element.getAsString());
            } else {
                problems.add(label + ": parents must be a string or string array");
            }
            break;
        }
        if (!found) {
            for (String key : List.of("parent", "Parent")) {
                if (!document.has(key)) continue;
                JsonElement element = document.get(key);
                if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                    values.add(element.getAsString());
                } else {
                    problems.add(label + ": parent must be a string");
                }
                break;
            }
        }
        return values;
    }

    private static void putParents(JsonObject document, List<String> parents) {
        document.remove("parent");
        document.remove("Parent");
        document.remove("parents");
        document.remove("Parents");
        if (parents.size() == 1) {
            document.addProperty("parent", parents.get(0));
        } else {
            JsonArray array = new JsonArray();
            parents.forEach(array::add);
            document.add("parents", array);
        }
    }

    private void validateMapParents(Map<String, MapModeProfile> profiles, List<String> problems) {
        for (Map.Entry<String, MapModeProfile> mode : profiles.entrySet()) {
            for (Scope scope : mode.getValue().scopes().values()) {
                String key = mode.getKey() + "/" + scope.id();
                for (String rawParent : scope.parents()) {
                    MapParentRef parent;
                    try {
                        parent = MapParentRef.parse(rawParent, mode.getKey());
                    } catch (IllegalArgumentException exception) {
                        problems.add(key + ": " + exception.getMessage());
                        continue;
                    }
                    if (!parent.isBase() && !profiles.getOrDefault(parent.modeId(),
                            new MapModeProfile(new MatchRules(parent.modeId()), Map.of(), Map.of()))
                            .scopes().containsKey(parent.mapId())) {
                        problems.add(key + ": missing rule parent " + parent.canonical());
                    }
                }
                if (hasMapParentCycle(new MapParentRef(mode.getKey(), scope.id()), profiles,
                        new LinkedHashSet<>())) {
                    problems.add(key + ": rule inheritance cycle");
                }
            }
        }
    }

    private boolean hasMapParentCycle(MapParentRef ref, Map<String, MapModeProfile> profiles,
                                      Set<String> path) {
        if (!path.add(ref.canonical())) return true;
        MapModeProfile profile = profiles.get(ref.modeId());
        Scope scope = profile == null ? null : profile.scopes().get(ref.mapId());
        boolean cycle = false;
        if (scope != null) {
            for (String rawParent : scope.parents()) {
                try {
                    MapParentRef parent = MapParentRef.parse(rawParent, ref.modeId());
                    if (parent.isBase()) continue;
                    MapModeProfile parentProfile = profiles.get(parent.modeId());
                    if (parentProfile != null && parentProfile.scopes().containsKey(parent.mapId())
                            && hasMapParentCycle(parent, profiles, path)) {
                        cycle = true;
                        break;
                    }
                } catch (IllegalArgumentException ignored) {
                    // Reported by the parent validation loop above.
                }
            }
        }
        path.remove(ref.canonical());
        return cycle;
    }

    private Map<String, MapModeProfile> resolveMapProfiles(Map<String, MapModeProfile> raw,
                                                           List<String> problems) {
        Map<String, MapModeProfile> resolved = new LinkedHashMap<>();
        for (Map.Entry<String, MapModeProfile> mode : raw.entrySet()) {
            Map<String, MatchRules> effective = new LinkedHashMap<>();
            for (String mapId : mode.getValue().scopes().keySet()) {
                List<RuleLayer> explicit = new ArrayList<>();
                List<RuleLayer> bases = new ArrayList<>();
                collectMapLayers(new MapParentRef(mode.getKey(), mapId), raw, explicit, bases,
                        new LinkedHashSet<>(), problems);
                MatchRules rules = new MatchRules(mode.getKey());
                applyMapLayers(rules, mode.getKey(), explicit, bases, problems);
                effective.put(mapId, rules);
            }
            resolved.put(mode.getKey(), new MapModeProfile(mode.getValue().base(), mode.getValue().scopes(),
                    Collections.unmodifiableMap(effective)));
        }
        return resolved;
    }

    /**
     * Collects inherited rule layers in priority order (highest first).
     * Explicit map overrides from all parents come before base-document
     * fallbacks, so a lower-priority parent's configured value still fills
     * keys that higher-priority parents left at their base defaults.
     */
    private void collectMapLayers(MapParentRef ref, Map<String, MapModeProfile> profiles,
                                  List<RuleLayer> explicit, List<RuleLayer> bases,
                                  Set<String> path, List<String> problems) {
        String key = ref.canonical();
        if (!path.add(key)) {
            problems.add("Rule inheritance cycle at " + key);
            return;
        }
        MapModeProfile profile = profiles.get(ref.modeId());
        if (ref.isBase()) {
            if (profile != null) bases.add(new RuleLayer(ref.modeId(), ruleObject(ref.modeId(), profile.base())));
            path.remove(key);
            return;
        }
        Scope scope = profile == null ? null : profile.scopes().get(ref.mapId());
        if (scope != null) {
            explicit.add(new RuleLayer(ref.modeId(), scope.rules()));
            for (String rawParent : scope.parents()) {
                try {
                    collectMapLayers(MapParentRef.parse(rawParent, ref.modeId()), profiles,
                            explicit, bases, path, problems);
                } catch (IllegalArgumentException exception) {
                    problems.add(key + ": " + exception.getMessage());
                }
            }
        }
        path.remove(key);
    }

    private void applyMapLayers(MatchRules result, String targetMode,
                                List<RuleLayer> explicit, List<RuleLayer> bases, List<String> problems) {
        for (int i = bases.size() - 1; i >= 0; i--) {
            applyMapLayer(result, targetMode, bases.get(i), problems);
        }
        for (int i = explicit.size() - 1; i >= 0; i--) {
            applyMapLayer(result, targetMode, explicit.get(i), problems);
        }
    }

    private void applyMapLayer(MatchRules target, String targetMode, RuleLayer layer, List<String> problems) {
        Set<String> allowedTarget = allowed(targetMode);
        JsonObject filtered = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : layer.rules().entrySet()) {
            if (allowedTarget.contains(entry.getKey())) {
                filtered.add(entry.getKey(), entry.getValue().deepCopy());
            }
        }
        apply(filtered, target, targetMode, layer.modeId() + "/rules", problems);
    }

    private MatchRules resolveInheritedRules(String childMode, List<MapParentRef> parents,
                                             Map<String, MapModeProfile> profiles, List<String> problems) {
        List<RuleLayer> explicit = new ArrayList<>();
        List<RuleLayer> bases = new ArrayList<>();
        for (MapParentRef parent : parents) {
            collectMapLayers(parent, profiles, explicit, bases, new LinkedHashSet<>(), problems);
        }
        MatchRules result = new MatchRules(childMode);
        applyMapLayers(result, childMode, explicit, bases, problems);
        return result;
    }

    private JsonObject ruleDiff(String modeId, MatchRules current, MatchRules inherited) {
        JsonObject currentObject = ruleObject(modeId, current);
        JsonObject inheritedObject = ruleObject(modeId, inherited);
        JsonObject overrides = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : currentObject.entrySet()) {
            if (!inheritedObject.has(entry.getKey()) || !inheritedObject.get(entry.getKey()).equals(entry.getValue())) {
                overrides.add(entry.getKey(), entry.getValue().deepCopy());
            }
        }
        return overrides;
    }

    private synchronized void mutateMap(String modeId, String mapId,
                                         java.util.function.Consumer<JsonObject> mutation) {
        if (GameModeRegistry.get(modeId).isEmpty()) throw new IllegalArgumentException("Unknown game mode: " + modeId);
        String normalizedMap = normalizeMap(mapId);
        Path target = mapPath(modeId, normalizedMap);
        JsonObject previous;
        try {
            previous = readMapDocument(target, modeId, normalizedMap, new ArrayList<>());
            JsonObject candidate = previous.deepCopy();
            mutation.accept(candidate);
            writeDocument(target, candidate);
            List<String> problems = reloadMapLayout(null);
            if (!problems.isEmpty()) {
                writeDocument(target, previous);
                reloadMapLayout(null);
                throw new IllegalArgumentException(String.join("; ", problems));
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Could not save " + modeId + "/" + normalizedMap + " rules: "
                    + message(exception), exception);
        }
    }

    private boolean mapScopeExists(MapParentRef ref) {
        if (ref.isBase()) return Files.isRegularFile(mapPath(ref.modeId(), "base"));
        MapModeProfile profile = mapProfiles.get(ref.modeId());
        if (profile != null && profile.scopes().containsKey(ref.mapId())) return true;
        return Files.isRegularFile(mapPath(ref.modeId(), ref.mapId()));
    }

    private static JsonObject readObjectAny(JsonObject parent, String key, String label, List<String> problems) {
        JsonElement existing = parent.has(key) ? parent.get(key) : parent.get(capitalize(key));
        if (existing == null || existing.isJsonNull()) return new JsonObject();
        if (existing.isJsonObject()) return existing.getAsJsonObject();
        problems.add(label + " must be an object");
        return new JsonObject();
    }

    private static String stringAny(JsonObject object, String key, String fallback) {
        JsonElement value = object.has(key) ? object.get(key) : object.get(capitalize(key));
        try { return value == null ? fallback : value.getAsString(); }
        catch (RuntimeException exception) { return fallback; }
    }

    private static String capitalize(String value) {
        return value == null || value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private static void putRule(JsonObject rules, String key, Object value) {
        if (value instanceof Boolean bool) rules.addProperty(key, bool);
        else if (value instanceof Integer integer) rules.addProperty(key, integer);
        else if (value instanceof Double decimal) rules.addProperty(key, decimal);
        else if (value instanceof String string) rules.addProperty(key, string);
        else if (value instanceof Set<?> values) {
            JsonArray array = new JsonArray();
            values.forEach(entry -> array.add(String.valueOf(entry)));
            rules.add(key, array);
        } else throw new IllegalArgumentException("Unsupported rule value");
    }

    private Path mapPath(String modeId, String mapId) {
        return mapDirectory.resolve(modeId).resolve(mapId).resolve(MapConfigRegistry.MAP_FILE);
    }

    /**
     * Recover a single missing profile on demand. This covers integrated
     * server timing and partial reload failures without requiring a match to
     * start or an explicit /sfgame reload before the GUI can edit rules.
     */
    private Profile loadProfile(String modeId) {
        if (directory == null) throw new IllegalStateException("SFGame rule config root is not initialized");
        if (GameModeRegistry.get(modeId).isEmpty()) {
            throw new IllegalArgumentException("Unknown game mode: " + modeId);
        }
        Path target = path(modeId);
        List<String> problems = new ArrayList<>();
        try {
            Files.createDirectories(directory);
            if (!Files.exists(target)) writeDocument(target, defaultDocument(modeId, new MatchRules(modeId)));
            Profile loaded;
            try (Reader reader = Files.newBufferedReader(target, StandardCharsets.UTF_8)) {
                JsonElement parsed = JsonParser.parseReader(reader);
                if (!parsed.isJsonObject()) throw new JsonParseException("root must be a JSON object");
                loaded = parse(modeId, parsed.getAsJsonObject(), problems);
            }
            if (loaded == null || !problems.isEmpty()) {
                throw new IllegalStateException("Could not load rule profile for " + modeId + ": "
                        + String.join("; ", problems));
            }
            Map<String, Profile> updated = new LinkedHashMap<>(profiles);
            updated.put(modeId, loaded);
            profiles = Collections.unmodifiableMap(updated);
            return loaded;
        } catch (IOException | JsonParseException exception) {
            throw new IllegalStateException("Could not load rule profile for " + modeId + ": "
                    + message(exception), exception);
        }
    }

    private Profile parse(String modeId, JsonObject document, List<String> problems) {
        int initialErrors = problems.size();
        JsonObject baseObject = readObject(document, "rules", modeId + "/rules", problems);
        MatchRules base = new MatchRules(modeId);
        apply(baseObject, base, modeId, modeId + "/rules", problems);

        Map<String, Scope> scopes = new LinkedHashMap<>();
        JsonObject mapsObject = readObject(document, "maps", modeId + "/maps", problems);
        for (Map.Entry<String, JsonElement> entry : mapsObject.entrySet()) {
            String id = normalizeMap(entry.getKey());
            if (!SFGameId.isValid(id)) { problems.add(modeId + "/maps: invalid map id " + entry.getKey()); continue; }
            if (!entry.getValue().isJsonObject()) { problems.add(modeId + "/maps." + id + " must be an object"); continue; }
            JsonObject raw = entry.getValue().getAsJsonObject();
            List<String> rawParents = readParentStrings(raw, modeId + "/maps." + id, problems);
            if (rawParents.isEmpty()) rawParents.add("base");
            List<String> parents = new ArrayList<>();
            for (String value : rawParents) {
                String parent = value == null ? "base" : value.trim().toLowerCase(Locale.ROOT);
                if (!"base".equals(parent) && !SFGameId.isValid(parent)) {
                    problems.add(modeId + "/maps." + id + ": invalid parent " + value);
                    continue;
                }
                if (!parents.contains(parent)) parents.add(parent);
            }
            if (parents.isEmpty()) parents.add("base");
            JsonObject overrides = readObject(raw, "rules", modeId + "/maps." + id + "/rules", problems);
            MatchRules validation = base.copy();
            apply(overrides, validation, modeId, modeId + "/maps." + id + "/rules", problems);
            scopes.put(id, new Scope(id, List.copyOf(parents), overrides.deepCopy()));
        }
        validateParents(modeId, scopes, problems);
        if (problems.size() != initialErrors) return null;

        Map<String, MatchRules> effective = new LinkedHashMap<>();
        for (String id : scopes.keySet()) resolve(id, modeId, base, scopes, effective, new LinkedHashSet<>(), problems);
        if (problems.size() != initialErrors) return null;
        return new Profile(document.deepCopy(), base, Collections.unmodifiableMap(scopes), Collections.unmodifiableMap(effective));
    }

    private MatchRules resolve(String id, String modeId, MatchRules base, Map<String, Scope> scopes,
                               Map<String, MatchRules> resolved, Set<String> stack, List<String> problems) {
        MatchRules cached = resolved.get(id);
        if (cached != null) return cached;
        Scope scope = scopes.get(id);
        if (scope == null) return base;
        List<RuleLayer> layers = new ArrayList<>();
        collectLegacyLayers(id, modeId, scopes, layers, new LinkedHashSet<>(), problems);
        MatchRules result = base.copy();
        for (int i = layers.size() - 1; i >= 0; i--) {
            apply(layers.get(i).rules(), result, modeId, modeId + "/maps." + id + "/rules", problems);
        }
        resolved.put(id, result);
        return result;
    }

    private void collectLegacyLayers(String id, String modeId, Map<String, Scope> scopes,
                                     List<RuleLayer> layers, Set<String> path, List<String> problems) {
        if (!path.add(id)) {
            problems.add(modeId + ": rule inheritance cycle at " + id);
            return;
        }
        Scope scope = scopes.get(id);
        if (scope != null) {
            layers.add(new RuleLayer(modeId, scope.rules()));
            for (String parent : scope.parents()) {
                if (!"base".equals(parent)) {
                    collectLegacyLayers(parent, modeId, scopes, layers, path, problems);
                }
            }
        }
        path.remove(id);
    }

    private void validateParents(String modeId, Map<String, Scope> scopes, List<String> problems) {
        for (Scope scope : scopes.values()) {
            for (String parent : scope.parents()) {
                if (!"base".equals(parent) && !scopes.containsKey(parent)) {
                    problems.add(modeId + "/maps." + scope.id() + ": missing parent " + parent);
                }
            }
            if (hasLegacyCycle(scope.id(), scopes, new LinkedHashSet<>())) {
                problems.add(modeId + ": rule inheritance cycle at " + scope.id());
            }
        }
    }

    private boolean hasLegacyCycle(String id, Map<String, Scope> scopes, Set<String> path) {
        if (!path.add(id)) return true;
        Scope scope = scopes.get(id);
        boolean cycle = false;
        if (scope != null) {
            for (String parent : scope.parents()) {
                if (!"base".equals(parent) && scopes.containsKey(parent)
                        && hasLegacyCycle(parent, scopes, path)) {
                    cycle = true;
                    break;
                }
            }
        }
        path.remove(id);
        return cycle;
    }

    private void apply(JsonObject source, MatchRules rules, String modeId, String label, List<String> problems) {
        for (Map.Entry<String, JsonElement> entry : source.entrySet()) {
            String key = entry.getKey();
            JsonElement value = entry.getValue();
            if ("mapBlockAllowlist".equals(key)) {
                try {
                    if (!value.isJsonArray()) throw new IllegalArgumentException("wrong JSON value type");
                    List<String> selectors = new ArrayList<>();
                    for (JsonElement selector : value.getAsJsonArray()) {
                        if (!selector.isJsonPrimitive() || !selector.getAsJsonPrimitive().isString()) {
                            throw new IllegalArgumentException("wrong JSON value type");
                        }
                        selectors.add(BlockAllowlist.normalize(selector.getAsString()));
                    }
                    rules.mapBlockAllowlist(selectors);
                } catch (RuntimeException exception) {
                    problems.add(label + ": invalid value for " + key);
                }
                continue;
            }
            AdminRuleCatalog.Definition definition = AdminRuleCatalog.find(modeId, key).orElse(null);
            if (definition == null) {
                problems.add(label + ": unknown or unavailable rule " + key);
                continue;
            }
            try {
                definition.set(rules, jsonValue(definition, value));
            } catch (RuntimeException exception) {
                problems.add(label + ": invalid value for " + key);
            }
        }
    }

    private static Object jsonValue(AdminRuleCatalog.Definition definition, JsonElement value) {
        if (!value.isJsonPrimitive()) throw new IllegalArgumentException("wrong JSON value type");
        JsonPrimitive primitive = value.getAsJsonPrimitive();
        return switch (definition.type()) {
            case BOOLEAN -> {
                if (!primitive.isBoolean()) throw new IllegalArgumentException("wrong JSON value type");
                yield primitive.getAsBoolean();
            }
            case INTEGER -> {
                if (!primitive.isNumber()) throw new IllegalArgumentException("wrong JSON value type");
                yield primitive.getAsInt();
            }
            case DECIMAL -> {
                if (!primitive.isNumber()) throw new IllegalArgumentException("wrong JSON value type");
                yield primitive.getAsDouble();
            }
            case ENUM -> {
                if (!primitive.isString()) throw new IllegalArgumentException("wrong JSON value type");
                yield AdminRuleCatalog.parse(definition, primitive.getAsString());
            }
        };
    }

    private Set<String> allowed(String modeId) {
        Set<String> result = new LinkedHashSet<>(NON_CATALOG_RULES);
        AdminRuleCatalog.forMode(modeId).forEach(definition -> result.add(definition.key()));
        return result;
    }

    private JsonObject defaultDocument(String modeId, MatchRules legacy) {
        JsonObject document = new JsonObject();
        document.add("rules", ruleObject(modeId, legacy));
        document.add("maps", new JsonObject());
        return document;
    }

    private JsonObject ruleObject(String modeId, MatchRules r) {
        JsonObject object = new JsonObject();
        for (AdminRuleCatalog.Definition definition : AdminRuleCatalog.forMode(modeId)) {
            String value = definition.value(r);
            switch (definition.type()) {
                case BOOLEAN -> object.addProperty(definition.key(), Boolean.parseBoolean(value));
                case INTEGER -> object.addProperty(definition.key(), Long.parseLong(value));
                case DECIMAL -> object.addProperty(definition.key(), Double.parseDouble(value));
                case ENUM -> object.addProperty(definition.key(), value);
            }
        }
        JsonArray allowlist = new JsonArray();
        r.mapBlockAllowlist().forEach(allowlist::add);
        object.add("mapBlockAllowlist", allowlist);
        return object;
    }

    private void writeDocument(Path target, JsonObject document) throws IOException {
        Files.createDirectories(target.getParent());
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(temporary, GSON.toJson(document) + System.lineSeparator(), StandardCharsets.UTF_8);
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private Path path(String modeId) { return directory.resolve(modeId + ".json"); }

    private static JsonObject object(JsonObject parent, String key, boolean create) {
        JsonElement existing = parent.get(key);
        if (existing != null && existing.isJsonObject()) return existing.getAsJsonObject();
        if (!create) return new JsonObject();
        JsonObject created = new JsonObject();
        parent.add(key, created);
        return created;
    }

    private static JsonObject readObject(JsonObject parent, String key, String label, List<String> problems) {
        JsonElement existing = parent.get(key);
        if (existing == null || existing.isJsonNull()) return new JsonObject();
        if (existing.isJsonObject()) return existing.getAsJsonObject();
        problems.add(label + " must be an object");
        return new JsonObject();
    }

    private static JsonObject scope(JsonObject maps, String mapId) {
        JsonElement existing = maps.get(mapId);
        if (existing != null && existing.isJsonObject()) return existing.getAsJsonObject();
        JsonObject created = new JsonObject();
        created.addProperty("parent", "base");
        created.add("rules", new JsonObject());
        maps.add(mapId, created);
        return created;
    }

    private static String string(JsonObject object, String key, String fallback) {
        try { return object.has(key) ? object.get(key).getAsString() : fallback; }
        catch (RuntimeException exception) { return fallback; }
    }

    private static String normalizeMap(String value) {
        return value == null || value.isBlank() ? "default" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String message(Throwable throwable) {
        return throwable.getMessage() == null ? throwable.getClass().getSimpleName() : throwable.getMessage();
    }

    private record Scope(String id, List<String> parents, JsonObject rules) { }
    private record RuleLayer(String modeId, JsonObject rules) { }
    private record MapModeProfile(MatchRules base, Map<String, Scope> scopes,
                                  Map<String, MatchRules> effective) { }
    private record Profile(JsonObject document, MatchRules base, Map<String, Scope> scopes,
                           Map<String, MatchRules> effective) { }
}
