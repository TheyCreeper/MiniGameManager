package dev.theycreeper.miniGameManager;

import dev.theycreeper.miniGameManager.commands.*;
import dev.theycreeper.miniGameManager.manager.MiniGameRepository;
import dev.theycreeper.miniGameManager.utils.ConfigHandler;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.Objects;
import java.util.logging.Level;

public final class MiniGameManager extends JavaPlugin {
    private static MiniGameManager instance;
    private MiniGameRepository repository;

    public static MiniGameManager getInstance() {
        return instance;
    }

    @Override
    public void onEnable() {
        // Plugin startup logic
        instance = this;
        handleConfig();
        repository = MiniGameRepository.getInstance();
        registerCommands();
//        getServer().getPluginManager().registerEvents(miniGameManager, this);
    }

    @Override
    public void onDisable() {
        try {
            if (repository != null) {
                repository.close();
                repository = null;
            }
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to close the database connection", e);
        }
    }

    private void handleConfig() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        ConfigHandler.getInstance().loadConfigValues();
    }

    private void registerCommands() {
        Objects.requireNonNull(this.getCommand("addgame")).setExecutor(new AddGameCommand());
        Objects.requireNonNull(this.getCommand("addmap")).setExecutor(new AddGameMap());
        Objects.requireNonNull(this.getCommand("editmap")).setExecutor(new EditMap());
        Objects.requireNonNull(this.getCommand("savexit")).setExecutor(new SaveExit());
        Objects.requireNonNull(this.getCommand("queue")).setExecutor(new QueueCommand());
    }
}
