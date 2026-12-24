package me.aim;

import com.google.gson.Gson;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class Config {
    public boolean enabled = true;
    public boolean bow = true;
    public boolean pearl = true;
    public boolean egg = true;
    public boolean snowball = true;
    public boolean glow = true;
    public boolean message = true;
    public boolean sideView = true;

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("aimtrajectory.json");
    public static Config INSTANCE = load();

    private static Config load() {
        try {
            Config config = new Gson().fromJson(Files.readString(FILE), Config.class);
            return config != null ? config : new Config();
        } catch (Exception e) {
            return new Config();
        }
    }

    public void save() {
        try {
            Files.writeString(FILE, new Gson().toJson(this));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
