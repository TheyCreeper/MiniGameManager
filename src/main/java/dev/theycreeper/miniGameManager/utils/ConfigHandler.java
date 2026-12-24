package dev.theycreeper.miniGameManager.utils;

import dev.theycreeper.miniGameManager.MiniGameManager;
import org.bukkit.configuration.file.FileConfiguration;

public class ConfigHandler {

    private static ConfigHandler instance;
    private String serverType;

    public static ConfigHandler getInstance() {
        if (instance == null) instance = new ConfigHandler();
        return instance;
    }

    public void loadConfigValues() {
        MiniGameManager.getInstance().reloadConfig();
        FileConfiguration config = MiniGameManager.getInstance().getConfig();
        serverType = config.getString("server-type");
    }

    public String getServerType() {
        return serverType;
    }
}
