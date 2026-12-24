package dev.theycreeper.miniGameManager;

import dev.theycreeper.miniGameManager.Listeners.ItemClickListener;
import dev.theycreeper.miniGameManager.commands.*;
import dev.theycreeper.miniGameManager.manager.SQLHandler;
import dev.theycreeper.miniGameManager.manager.QueueManager;
import dev.theycreeper.miniGameManager.manager.MapManager;
import dev.theycreeper.miniGameManager.api.MiniGameProvider;
import dev.theycreeper.miniGameManager.Listeners.TabListener;
import dev.theycreeper.miniGameManager.utils.ConfigHandler;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.logging.Level;

public final class MiniGameManager extends JavaPlugin {
    private static MiniGameManager instance;
    private SQLHandler repository;
    private QueueManager queueManager;
    private TabListener tabListener;
    private ItemClickListener itemClickListener;
    public static MiniGameManager getInstance() {
        return instance;
    }

    @Override
    public void onEnable() {
        // Plugin startup logic
        instance = this;
        handleConfig();
        itemClickListener = new ItemClickListener();
        repository = SQLHandler.getInstance();
        queueManager = new QueueManager(this);
        getServer().getPluginManager().registerEvents(queueManager, this);
        tabListener = new TabListener();
        getServer().getPluginManager().registerEvents(tabListener, this);
        tabListener.initialize();
        getServer().getScheduler().runTaskTimer(this, queueManager::tick, 20L, 20L);
        getServer().getPluginManager().registerEvents(itemClickListener, this);
        registerCommands();
//        getServer().getPluginManager().registerEvents(miniGameManager, this);
    }

    @Override
    public void onDisable() {
        if (queueManager != null) queueManager.shutdown();
        MapManager.getInstance().shutdown();
        if (tabListener != null) tabListener.shutdown();
        try {
            if (repository != null) {
                repository.close();
                repository = null;
            }
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to close the database connection", e);
        }
    }

    public void registerGame(Plugin owner, MiniGameProvider provider) {
        queueManager.register(owner, provider);
    }

    public void unregisterGame(Plugin owner, String gameId) {
        queueManager.unregister(owner, gameId);
    }

    public QueueManager getQueueManager() {
        return queueManager;
    }

    /** Opens a connection to the shared database; the caller must close it. */
    public Connection getSqlConnection() throws SQLException {
        return dev.theycreeper.partyLib.manager.SQLHandler.getInstance().openConnection();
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
