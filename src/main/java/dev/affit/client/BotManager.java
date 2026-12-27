package dev.affit.client;

import org.geysermc.mcprotocollib.auth.SessionService;
import org.geysermc.mcprotocollib.network.ClientSession;
import org.geysermc.mcprotocollib.network.Session;
import org.geysermc.mcprotocollib.network.event.session.SessionAdapter;
import org.geysermc.mcprotocollib.network.factory.ClientNetworkSessionFactory;
import org.geysermc.mcprotocollib.protocol.MinecraftConstants;
import org.geysermc.mcprotocollib.protocol.MinecraftProtocol;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatCommandPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundPlayerInputPacket;

import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class BotManager {
    private static final int MAX_BOTS = 50;
    private final List<Bot> bots = new ArrayList<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "AffitClient-bot-scheduler");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicInteger nameCounter = new AtomicInteger(1);
    private volatile int cooldownSeconds = 2;

    synchronized void add(int count, String serverAddress) {
        if (count < 1 || count > MAX_BOTS) throw new IllegalArgumentException("Количество должно быть от 1 до " + MAX_BOTS + ".");
        HostPort target = HostPort.parse(serverAddress);
        int available = MAX_BOTS - bots.size();
        if (count > available) throw new IllegalArgumentException("Лимит " + MAX_BOTS + " ботов. Свободно: " + available + ".");
        for (int i = 0; i < count; i++) {
            final int index = i;
            scheduler.schedule(() -> connectBot(target), (long) index * cooldownSeconds, TimeUnit.SECONDS);
        }
        AffitClient.tell("Запланировано подключение " + count + " ботов к " + target.host + ":" + target.port + ".");
    }

    private synchronized void connectBot(HostPort target) {
        if (bots.size() >= MAX_BOTS) return;
        String username = "AffitBot" + nameCounter.getAndIncrement();
        MinecraftProtocol protocol = new MinecraftProtocol(username);
        ClientSession session = ClientNetworkSessionFactory.factory()
                .setRemoteSocketAddress(new InetSocketAddress(target.host, target.port))
                .setProtocol(protocol)
                .create();
        session.setFlag(MinecraftConstants.SESSION_SERVICE_KEY, new SessionService());
        Bot bot = new Bot(session);
        bots.add(bot);
        session.addListener(new SessionAdapter() {
            @Override
            public void packetReceived(Session session, org.geysermc.mcprotocollib.network.packet.Packet packet) {
                if (packet instanceof ClientboundLoginPacket login) bot.entityId = login.getEntityId();
            }
            @Override
            public void disconnected(org.geysermc.mcprotocollib.network.event.session.DisconnectedEvent event) {
                synchronized (BotManager.this) { bots.remove(bot); }
            }
        });
        session.connect();
    }

    synchronized void chat(String message) {
        forEachConnected(bot -> bot.session.send(new ServerboundChatPacket(message, Instant.now().toEpochMilli(), 0L, null, 0, new BitSet(), 0)));
        AffitClient.tell("Сообщение отправлено ботам.");
    }

    synchronized void command(String command) {
        String normalized = command.startsWith("/") ? command.substring(1) : command;
        forEachConnected(bot -> bot.session.send(new ServerboundChatCommandPacket(normalized)));
        AffitClient.tell("Команда отправлена ботам.");
    }

    synchronized void jump() {
        forEachConnected(bot -> bot.session.send(new ServerboundPlayerInputPacket(false, false, false, false, true, false, false)));
        AffitClient.tell("Прыжок отправлен ботам.");
    }

    synchronized void shift() {
        forEachConnected(bot -> bot.session.send(new ServerboundPlayerInputPacket(false, false, false, false, false, true, false)));
        AffitClient.tell("Shift отправлен ботам.");
    }

    synchronized void move(String direction) {
        forEachConnected(bot -> {
            boolean forward = direction.equalsIgnoreCase("forward");
            boolean backward = direction.equalsIgnoreCase("backward");
            boolean left = direction.equalsIgnoreCase("left");
            boolean right = direction.equalsIgnoreCase("right");
            bot.session.send(new ServerboundPlayerInputPacket(forward, backward, left, right, false, false, false));
        });
        AffitClient.tell("Ввод движения отправлен ботам.");
    }

    synchronized void moveTo(String player) {
        AffitClient.tell("moveTo пока не реализован: требуется отслеживание позиций игроков. Цель: " + player);
    }

    synchronized void attack(String player) {
        AffitClient.tell("attack пока не реализован: требуется сопоставление ника игрока с entity ID. Цель: " + player);
    }

    synchronized void stop() {
        for (Bot bot : List.copyOf(bots)) {
            try { bot.session.disconnect("Stopped by AffitClient"); } catch (Exception ignored) { }
        }
        bots.clear();
        AffitClient.tell("Все боты отключены.");
    }

    void setCooldownSeconds(int seconds) {
        if (seconds < 0 || seconds > 60) throw new IllegalArgumentException("Кулдаун должен быть от 0 до 60 секунд.");
        cooldownSeconds = seconds;
        AffitClient.tell("Кулдаун входа установлен: " + seconds + " сек.");
    }

    int getCooldownSeconds() { return cooldownSeconds; }

    private void forEachConnected(java.util.function.Consumer<Bot> action) {
        for (Bot bot : List.copyOf(bots)) if (bot.session.isConnected()) action.accept(bot);
    }

    private static final class Bot {
        private final ClientSession session;
        private int entityId = -1;
        private Bot(ClientSession session) { this.session = session; }
    }

    private record HostPort(String host, int port) {
        static HostPort parse(String address) {
            String host = address.trim();
            int port = 25565;
            if (host.startsWith("[")) {
                int end = host.indexOf(']');
                if (end < 0) throw new IllegalArgumentException("Некорректный IPv6 адрес.");
                String suffix = host.substring(end + 1);
                String rawHost = host.substring(1, end);
                if (suffix.startsWith(":")) port = Integer.parseInt(suffix.substring(1));
                host = rawHost;
            } else {
                int colon = host.lastIndexOf(':');
                if (colon > 0 && host.indexOf(':') == colon) {
                    port = Integer.parseInt(host.substring(colon + 1));
                    host = host.substring(0, colon);
                }
            }
            if (host.isBlank() || port < 1 || port > 65535) throw new IllegalArgumentException("Некорректный адрес сервера.");
            return new HostPort(host, port);
        }
    }
}
