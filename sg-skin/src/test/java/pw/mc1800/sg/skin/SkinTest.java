package pw.mc1800.sg.skin;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SkinTest {
    private static final String HASH = "b6a926f4b4c899f201db9a41dec399c6f81cdfe517111f609c198c6d949b07dd";

    @Test
    void readsBothModels() {
        var normal = LittleSkinTexture.parse("{\"username\":\"a\",\"skins\":{\"default\":\"" + HASH + "\"},\"cape\":null}");
        assertEquals("https://littleskin.cn/textures/" + HASH, normal.orElseThrow().url());
        assertFalse(normal.orElseThrow().slim());
        assertTrue(LittleSkinTexture.parse("{\"skins\":{\"slim\":\"" + HASH + "\"}}").orElseThrow().slim());
    }

    @Test
    void missingOrBadDataIsEmpty() {
        for (String json : new String[]{"{}", "", "oops{", "{\"skins\":null}", "{\"skins\":{\"default\":null}}",
                "{\"skins\":{\"default\":\"../../x\"}}"}) {
            assertTrue(LittleSkinTexture.parse(json).isEmpty(), json);
        }
    }

    @Test
    void keepsSkinChosenByPlayer() {
        assertTrue(SkinPlugin.mayReplace(null, null));
        assertTrue(SkinPlugin.mayReplace("u1", "u1"));
        assertFalse(SkinPlugin.mayReplace(null, "Notch"));
        assertFalse(SkinPlugin.mayReplace("u1", "Notch"));
        assertFalse(SkinPlugin.mayReplace("u1", null));
    }
}
