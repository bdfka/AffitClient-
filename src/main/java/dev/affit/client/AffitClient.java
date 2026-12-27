package dev.affit.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class AffitClient implements ClientModInitializer {
    private static final BotManager BOTS = new BotManager();

    @Override
    public void onInitializeClient() {
        ClientSendMessageEvents.ALLOW_CHAT.register(message -> {
            if (!message.startsWith("#bot")) return true;
            handle(message);
            return false;
        });
    }

    private static void handle(String raw) {
        String[] args = raw.trim().split("\\s+", 3);
        if (args.length < 2) { help(); return; }
        try {
            switch (args[1].toLowerCase()) {
                case "add" -> {
                    if (args.length < 3) { tell("Использование: #bot add <количество>"); return; }
                    BOTS.add(Integer.parseInt(args[2]), currentServerAddress());
                }
                case "chat" -> {
                    if (args.length < 3) { tell("Использование: #bot chat <сообщение>"); return; }
                    BOTS.chat(args[2]);
                }
                case "command" -> {
                    if (args.length < 3) { tell("Использование: #bot command <команда>"); return; }
                    BOTS.command(args[2]);
                }
                case "stop" -> BOTS.stop();
                case "cooldown" -> {
                    if (args.length == 3) BOTS.setCooldownSeconds(Integer.parseInt(args[2]));
                    else tell("Кулдаун входа: " + BOTS.getCooldownSeconds() + " сек. Использование: #bot cooldown <секунды>");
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
            tell("Ожидалось число.");
        } catch (Exception exception) {
            tell("Ошибка: " + exception.getMessage());
        }
    }

    private static String currentServerAddress() {
        var server = Minecraft.getInstance().getCurrentServer();
        if (server == null || server.ip == null || server.ip.isBlank())
            throw new IllegalStateException("Сначала подключись к серверу Minecraft.");
        return server.ip;
    }

    static void tell(String message) {
        Minecraft client = Minecraft.getInstance();
        if (client.gui != null) client.gui.getChat().addMessage(Component.literal("[AffitClient] " + message));
    }

    private static void help() {
        tell("Команды: #bot add <кол-во>, chat <текст>, command <команда>, moveTo <игрок>, attack <игрок>, stop, cooldown <сек>, jump, shift, backward, forward, right, left");
    }
}
