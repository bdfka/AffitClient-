package dev.affit.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class AffitClient implements ClientModInitializer {
    private static final BotManager BOTS = new BotManager();
    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("affitclient.properties");
    private static String customServerAddress;
    private static String botPassword;

    @Override
    public void onInitializeClient() {
        loadConfig();
        ClientSendMessageEvents.ALLOW_CHAT.register(message -> {
            if (!message.startsWith("#bot")) return true;
            handle(message);
            return false;
        });
    }

    private static void handle(String raw) {
        String[] args = raw.trim().split("\\s+", 4);
        if (args.length < 2) { help(); return; }
        try {
            switch (args[1].toLowerCase()) {
                case "help" -> help();
                case "ip" -> handleIp(args);
                case "setpass" -> {
                    if (args.length < 3) { tell("Использование: #bot setpass <пароль>"); return; }
                    botPassword = args[2];
                    BOTS.setPassword(botPassword);
                    saveConfig();
                }
                case "add" -> {
                    if (args.length < 3) { tell("Использование: #bot add <количество>"); return; }
                    BOTS.add(Integer.parseInt(args[2]), customServerAddress == null ? currentServerAddress() : customServerAddress);
                }
                case "chat" -> {
                    if (args.length < 3) { tell("Использование: #bot chat <сообщение>"); return; }
                    BOTS.chat(args[2] + (args.length == 4 ? " " + args[3] : ""));
                }
                case "command" -> {
                    if (args.length < 3) { tell("Использование: #bot command <команда>"); return; }
                    BOTS.command(args[2] + (args.length == 4 ? " " + args[3] : ""));
                }
                case "stop" -> BOTS.stop();
                case "cooldown" -> {
                    if (args.length >= 3) BOTS.setCooldownSeconds(Integer.parseInt(args[2]));
                    else tell("Кулдаун входа: " + BOTS.getCooldownSeconds() + " сек. Использование: #bot cooldown <секунды 0-60>");
                }
                case "jump" -> BOTS.jump();
                case "shift" -> BOTS.shift();
                case "forward", "backward", "left", "right" -> BOTS.move(args[1]);
                case "moveto" -> {
                    if (args.length < 3) tell("Использование: #bot moveTo <игрок>");
                    else BOTS.moveTo(args[2]);
                }
                case "attack" -> {
                    if (args.length < 3) tell("Использование: #bot attack <игрок>");
                    else BOTS.attack(args[2]);
                }
                default -> help();
            }
        } catch (NumberFormatException exception) {
            tell("Ожидалось число. Проверь синтаксис: #bot help");
        } catch (Exception exception) {
            tell("Ошибка: " + exception.getMessage());
        }
    }

    private static void handleIp(String[] args) {
        if (args.length == 2) {
            tell("Адрес ботов: " + (customServerAddress == null ? "не задан (используется текущий сервер)" : customServerAddress));
            tell("Задать: #bot ip set <адрес:порт>");
            return;
        }
        if (!args[2].equalsIgnoreCase("set") || args.length < 4) {
            tell("Использование: #bot ip set <адрес:порт>");
            return;
        }
        String address = args[3].trim();
        validateAddress(address);
        customServerAddress = address;
        saveConfig();
        tell("Адрес для новых ботов сохранён: " + address);
    }

    private static void validateAddress(String address) {
        if (address.isBlank() || address.chars().anyMatch(Character::isWhitespace))
            throw new IllegalArgumentException("Укажи адрес в формате host:port.");
        String portText;
        if (address.startsWith("[")) {
            int end = address.indexOf(']');
            if (end < 2 || end + 1 >= address.length() || address.charAt(end + 1) != ':')
                throw new IllegalArgumentException("Для IPv6 используй формат [адрес]:порт.");
            portText = address.substring(end + 2);
        } else {
            int colon = address.lastIndexOf(':');
            if (colon <= 0 || address.indexOf(':') != colon)
                throw new IllegalArgumentException("Используй формат host:port (IPv6 — [адрес]:порт).");
            portText = address.substring(colon + 1);
        }
        int port;
        try { port = Integer.parseInt(portText); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Порт должен быть числом от 1 до 65535."); }
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Порт должен быть от 1 до 65535.");
    }

    private static void loadConfig() {
        if (!Files.exists(CONFIG)) return;
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(CONFIG)) {
            properties.load(input);
            botPassword = properties.getProperty("bot-password");
            if (botPassword != null && !botPassword.isBlank()) BOTS.setPassword(botPassword);
            String address = properties.getProperty("server-address");
            if (address != null && !address.isBlank()) {
                validateAddress(address);
                customServerAddress = address;
            }
        } catch (IOException | IllegalArgumentException exception) {
            tell("Не удалось загрузить affitclient.properties: " + exception.getMessage());
        }
    }

    private static void saveConfig() {
        Properties properties = new Properties();
        if (customServerAddress != null) properties.setProperty("server-address", customServerAddress);
        if (botPassword != null) properties.setProperty("bot-password", botPassword);
        try {
            Files.createDirectories(CONFIG.getParent());
            try (OutputStream output = Files.newOutputStream(CONFIG)) {
                properties.store(output, "AffitClient settings");
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Не удалось сохранить адрес в конфиг.", exception);
        }
    }

    private static String currentServerAddress() {
        var server = Minecraft.getInstance().getCurrentServer();
        if (server == null || server.ip == null || server.ip.isBlank())
            throw new IllegalStateException("Сначала подключись к серверу или задай адрес: #bot ip set <адрес:порт>.");
        return server.ip;
    }

    static void tell(String message) {
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            if (client.gui != null) {
                var prefix = Component.literal("[AffitClient]").withStyle(ChatFormatting.AQUA);
                client.gui.getChat().addMessage(prefix.append(Component.literal(" " + message)));
            }
        });
    }

    private static void help() {
        tell("Справка AffitClient — команды:");
        tell("#bot add <кол-во> — подключить ботов (максимум 50)");
        tell("#bot ip set <адрес:порт> — задать адрес сервера для ботов");
        tell("#bot ip — показать сохранённый адрес");
        tell("#bot setpass <пароль> — сохранить пароль регистрации/входа ботов");
        tell("#bot chat <текст> — отправить сообщение от ботов");
        tell("#bot command <команда> — выполнить команду от ботов");
        tell("#bot moveTo <игрок> — идти к видимому игроку");
        tell("#bot attack <игрок> — преследовать и атаковать видимого игрока");
        tell("#bot stop — отключить всех ботов");
        tell("#bot cooldown <сек> — задержка между подключениями (0-60)");
        tell("#bot jump | shift | forward | backward | left | right — управление");
        tell("Пример: #bot ip set play.example.net:25565, затем #bot add 3");
    }
}
