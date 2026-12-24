package pw.mc1800.sg.skin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import java.util.Optional;
import java.util.regex.Pattern;

/** LittleSkin 角色当前用的皮肤：材质哈希 + 是否细手臂。 */
record LittleSkinTexture(String hash, boolean slim) {

    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");

    String url() {
        return "https://littleskin.cn/textures/" + hash;
    }

    /** 解析 https://littleskin.cn/csl/角色名.json；没有角色或没设皮肤时返回空。 */
    static Optional<LittleSkinTexture> parse(String json) {
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (JsonSyntaxException e) {
            return Optional.empty();
        }
        if (!root.isJsonObject() || !(root.getAsJsonObject().get("skins") instanceof JsonObject skins)) {
            return Optional.empty();
        }
        Optional<LittleSkinTexture> normal = read(skins, "default", false);
        return normal.isPresent() ? normal : read(skins, "slim", true);
    }

    private static Optional<LittleSkinTexture> read(JsonObject skins, String key, boolean slim) {
        JsonElement value = skins.get(key);
        if (value == null || !value.isJsonPrimitive() || !HASH.matcher(value.getAsString()).matches()) {
            return Optional.empty();
        }
        return Optional.of(new LittleSkinTexture(value.getAsString(), slim));
    }
}
