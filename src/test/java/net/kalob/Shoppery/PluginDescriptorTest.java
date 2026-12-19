package net.kalob.Shoppery;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class PluginDescriptorTest {

    private static YamlConfiguration load(String name) throws Exception {
        try (InputStream in = PluginDescriptorTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(in, name + " missing");
            return YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    @Test
    void mainClassExistsAndIsAPlugin() throws Exception {
        String main = load("plugin.yml").getString("main");
        assertEquals("net.kalob.Shoppery.ShopperyPlugin", main);
        Class<?> cls = Class.forName(main, false, getClass().getClassLoader());
        assertTrue(JavaPlugin.class.isAssignableFrom(cls));
    }

    @Test
    void targetsMinecraft26_4_1() throws Exception {
        assertEquals("26.4.1", load("plugin.yml").getString("api-version"));
    }

    @Test
    void versionWasFilledInByTheBuild() throws Exception {
        String version = load("plugin.yml").getString("version");
        assertNotNull(version);
        assertFalse(version.contains("${"), "version placeholder was not expanded: " + version);
    }

    @Test
    void commandAndPermissionsAreDeclared() throws Exception {
        YamlConfiguration yml = load("plugin.yml");
        assertTrue(yml.isConfigurationSection("commands.shop"));
        assertEquals("op", yml.getString("permissions.shoppery.admin.default"));
        assertEquals("true", yml.getString("permissions.shoppery.use.default"));
    }

    @Test
    void defaultConfigIsSensible() throws Exception {
        YamlConfiguration config = load("config.yml");
        assertTrue(config.getInt("customers.min-seconds-between") <= config.getInt("customers.max-seconds-between"));
        assertTrue(config.getInt("shop.default-radius") <= config.getInt("shop.max-radius"));
        assertTrue(config.getDouble("customers.buy-chance") > 0);
    }
}
