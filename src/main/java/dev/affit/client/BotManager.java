package dev.affit.client;

import org.geysermc.mcprotocollib.auth.SessionService;
import org.geysermc.mcprotocollib.network.ClientSession;
import org.geysermc.mcprotocollib.network.Session;
import org.geysermc.mcprotocollib.network.event.session.SessionAdapter;
import org.geysermc.mcprotocollib.network.factory.ClientNetworkSessionFactory;
import org.geysermc.mcprotocollib.protocol.MinecraftConstants;
import org.geysermc.mcprotocollib.protocol.MinecraftProtocol;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.InteractAction;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatCommandPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundPlayerInputPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundInteractPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerPosPacket;

import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class BotManager {
    private static final int MAX_BOTS = 50;
    private final List<Bot> bots = new ArrayList<>();
    private final Map<UUID, String> playerNames = new HashMap<>();
    private final Map<Integer, TrackedEntity> entities = new HashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "AffitClient-bot-scheduler");
        thread.setDaemon(true);
        return thread;
    });
    private final java.util.concurrent.ExecutorService connectionExecutor = Executors.newCachedThreadPool(r -> {
        Thread thread = new Thread(r, "AffitClient-bot-connect");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicInteger nameCounter = new AtomicInteger(1);
    private volatile int cooldownSeconds = 2;
    private volatile String password;

    BotManager() {
        scheduler.scheduleAtFixedRate(this::tickBots, 50, 50, TimeUnit.MILLISECONDS);
    }

    synchronized void add(int count, String serverAddress) {
        if (count < 1 || count > MAX_BOTS) throw new IllegalArgumentException("Количество должно быть от 1 до " + MAX_BOTS + ".");
        HostPort target = HostPort.parse(serverAddress);
        int available = MAX_BOTS - bots.size();
        if (count > available) throw new IllegalArgumentException("Лимит " + MAX_BOTS + " ботов. Свободно: " + available + ".");
        for (int i = 0; i < count; i++) {
            final int index = i;
            scheduler.schedule(() -> {
                try {
                    connectionExecutor.execute(() -> {
                        try {
                            connectBot(target);
                        } catch (Throwable error) {
                            AffitClient.tell("Ошибка подключения бота: " + error.getClass().getSimpleName()
                                    + ": " + String.valueOf(error.getMessage()));
                        }
                    });
                } catch (Throwable error) {
                    AffitClient.tell("Ошибка задачи подключения: " + error.getClass().getSimpleName()
                            + ": " + String.valueOf(error.getMessage()));
                }
            }, (long) index * cooldownSeconds, TimeUnit.SECONDS);
        }
        AffitClient.tell("Запланировано подключение " + count + " ботов к " + target.host + ":" + target.port + ".");
    }

    private void connectBot(HostPort target) {
        synchronized (this) {
            if (bots.size() >= MAX_BOTS) {
                AffitClient.tell("Достигнут лимит ботов: " + MAX_BOTS + ".");
                return;
            }
        }
        String username = "AffitBot" + nameCounter.getAndIncrement();
        AffitClient.tell(username + ": начинаю подключение к " + target.host + ":" + target.port + ".");
        AffitClient.tell(username + ": создаю протокол...");
        MinecraftProtocol protocol = new MinecraftProtocol(username);
        AffitClient.tell(username + ": создаю сетевую сессию...");
        ClientSession session = ClientNetworkSessionFactory.factory()
                .setRemoteSocketAddress(new InetSocketAddress(target.host, target.port))
                .setProtocol(protocol)
                .create();
        session.setFlag(MinecraftConstants.SESSION_SERVICE_KEY, new SessionService());
        Bot bot = new Bot(session, username);
        synchronized (this) { bots.add(bot); }
        session.addListener(new SessionAdapter() {
            @Override
            public void packetReceived(Session ignored, org.geysermc.mcprotocollib.network.packet.Packet packet) {
                if (packet instanceof ClientboundLoginPacket login) {
                    bot.entityId = login.getEntityId();
                    bot.loggedIn = true;
                    AffitClient.tell(username + ": сервер принял подключение.");
                    sendRegister(bot, username);
                } else {
                    handleAuthMessage(packet, bot, username);
                }
                trackPacket(packet, bot);
            }
            @Override
            public void disconnected(org.geysermc.mcprotocollib.network.event.session.DisconnectedEvent event) {
                synchronized (BotManager.this) { bots.remove(bot); }
                AffitClient.tell(username + ": соединение закрыто сервером. Причина: " + disconnectReason(event));
            }
        });
        try {
            AffitClient.tell(username + ": сессия создана, запускаю соединение...");
            session.connect();
            AffitClient.tell(username + ": вызов connect() завершился.");
        } catch (Throwable exception) {
            synchronized (BotManager.this) { bots.remove(bot); }
            AffitClient.tell(username + ": ошибка подключения: " + exception.getClass().getSimpleName()
                    + ": " + exception.getMessage());
        }
    }


    private static String disconnectReason(Object event) {
        for (String methodName : new String[]{"getReason", "getDisconnectReason", "getCause"}) {
            try {
                Object value = event.getClass().getMethod(methodName).invoke(event);
                if (value != null) return value.toString();
            } catch (ReflectiveOperationException ignored) {
                // Try the next known accessor.
            }
        }
        return event == null ? "причина не передана" : event.toString();
    }

    void setPassword(String value) {
        if (value == null || value.isBlank() || value.chars().anyMatch(Character::isWhitespace))
            throw new IllegalArgumentException("Пароль не должен быть пустым или содержать пробелы.");
        password = value;
        AffitClient.tell("Пароль для авторизации ботов установлен.");
    }

    private void sendRegister(Bot bot, String username) {
        String pass = password;
        if (pass == null || pass.isBlank()) {
            AffitClient.tell(username + ": задай пароль командой #bot setpass <пароль>, затем переподключи бота.");
            return;
        }
        if (!bot.authAttempted) {
            bot.authAttempted = true;
            bot.session.send(new ServerboundChatCommandPacket("register " + pass + " " + pass));
            scheduler.schedule(() -> sendLoginFallback(bot, username), 2, TimeUnit.SECONDS);
        }
    }

    private void sendLoginFallback(Bot bot, String username) {
        String pass = password;
        if (pass == null || pass.isBlank() || !bot.session.isConnected() || bot.loginAttempted) return;
        bot.loginAttempted = true;
        bot.session.send(new ServerboundChatCommandPacket("login " + pass));
    }

    private void handleAuthMessage(Object packet, Bot bot, String username) {
        if (password == null || !bot.loggedIn || bot.loginAttempted) return;
        String type = packet.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
        if (!type.contains("chat") && !type.contains("system") && !type.contains("game")) return;
        String message = extractMessage(packet).toLowerCase(java.util.Locale.ROOT);
        message = message.replaceAll("§[0-9a-fk-or]", "").replaceAll("[^\\p{L}\\p{N}/ ]", " ");
        boolean alreadyRegistered =
                message.contains("already registered") ||
                message.contains("already have an account") ||
                message.contains("already registered") ||
                message.contains("уже зарегистр") ||
                message.contains("уже зарег") ||
                message.contains("аккаунт уже") ||
                message.contains("please login") ||
                message.contains("use /login") ||
                message.contains("используй /login") ||
                message.contains("войдите командой /login");
        if (alreadyRegistered) {
            bot.loginAttempted = true;
            bot.session.send(new ServerboundChatCommandPacket("login " + password));
        }
    }

    private static String extractMessage(Object packet) {
        StringBuilder result = new StringBuilder();
        for (String methodName : new String[]{"getContent", "getMessage", "getText", "getComponent", "getChat"}) {
            try {
                Object value = packet.getClass().getMethod(methodName).invoke(packet);
                if (value != null) {
                    result.append(' ').append(value);
                    try {
                        Object plain = value.getClass().getMethod("getString").invoke(value);
                        if (plain != null) result.append(' ').append(plain);
                    } catch (ReflectiveOperationException ignored) { }
                }
            } catch (ReflectiveOperationException ignored) { }
        }
        return result.toString();
    }

    private synchronized void trackPacket(Object packet, Bot sourceBot) {
        String type = packet.getClass().getSimpleName();
        try {
            if (type.equals("ClientboundPlayerInfoUpdatePacket")) {
                Object entries = call(packet, "getEntries");
                if (entries instanceof Iterable<?> iterable) {
                    for (Object entry : iterable) {
                        Object profile = call(entry, "getProfile");
                        if (profile != null) {
                            Object id = call(profile, "getId");
                            Object name = call(profile, "getName");
                            if (id instanceof UUID uuid && name instanceof String playerName)
                                playerNames.put(uuid, playerName);
                        }
                    }
                }
            } else if (type.equals("ClientboundAddEntityPacket")) {
                int id = number(call(packet, "getEntityId", "getId")).intValue();
                Object uuidValue = call(packet, "getUuid", "getUUID");
                if (uuidValue instanceof UUID uuid) {
                    entities.put(id, new TrackedEntity(id, uuid,
                            number(call(packet, "getX")).doubleValue(),
                            number(call(packet, "getY")).doubleValue(),
                            number(call(packet, "getZ")).doubleValue()));
                }
            } else if (type.equals("ClientboundPlayerPositionPacket")) {
                sourceBot.x = number(call(packet, "getX")).doubleValue();
                sourceBot.y = number(call(packet, "getY")).doubleValue();
                sourceBot.z = number(call(packet, "getZ")).doubleValue();
                sourceBot.hasPosition = true;
            } else if (type.equals("ClientboundTeleportEntityPacket")) {
                int id = number(call(packet, "getEntityId", "getId")).intValue();
                TrackedEntity entity = entities.get(id);
                if (entity != null) entity.set(number(call(packet, "getX")).doubleValue(),
                        number(call(packet, "getY")).doubleValue(), number(call(packet, "getZ")).doubleValue());
            } else if (type.startsWith("ClientboundMoveEntityPos")) {
                int id = number(call(packet, "getEntityId", "getId")).intValue();
                TrackedEntity entity = entities.get(id);
                if (entity != null) entity.set(entity.x + number(call(packet, "getMoveX", "getDeltaX")).doubleValue(),
                        entity.y + number(call(packet, "getMoveY", "getDeltaY")).doubleValue(),
                        entity.z + number(call(packet, "getMoveZ", "getDeltaZ")).doubleValue());
            } else if (type.equals("ClientboundRemoveEntitiesPacket")) {
                Object ids = call(packet, "getEntityIds");
                if (ids instanceof Iterable<?> iterable) for (Object id : iterable) entities.remove(((Number) id).intValue());
            }
        } catch (ReflectiveOperationException | ClassCastException | NullPointerException ignored) {
            // Unknown packet shape: keep the last known entity state.
        }
    }

    private static Object call(Object target, String... names) throws ReflectiveOperationException {
        for (String name : names) {
            try {
                Method method = target.getClass().getMethod(name);
                return method.invoke(target);
            } catch (NoSuchMethodException ignored) { }
        }
        throw new NoSuchMethodException(String.join("/", names));
    }

    private static Number number(Object value) {
        if (value instanceof Number number) return number;
        throw new IllegalArgumentException("Packet field is not numeric");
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
            bot.moveTarget = null;
            bot.attackTarget = null;
            boolean forward = direction.equalsIgnoreCase("forward");
            boolean backward = direction.equalsIgnoreCase("backward");
            boolean left = direction.equalsIgnoreCase("left");
            boolean right = direction.equalsIgnoreCase("right");
            bot.session.send(new ServerboundPlayerInputPacket(forward, backward, left, right, false, false, false));
        });
        AffitClient.tell("Ввод движения отправлен ботам.");
    }

    synchronized void moveTo(String player) {
        TrackedEntity target = findPlayer(player);
        if (target == null) {
            AffitClient.tell("Игрок '" + player + "' пока не найден в отслеживаемых сущностях. Подожди, пока он появится в поле зрения ботов.");
            return;
        }
        forEachConnected(bot -> {
            bot.attackTarget = null;
            bot.moveTarget = player;
        });
        AffitClient.tell("Боты идут к игроку " + player + " (по прямой, без обхода препятствий).");
    }

    synchronized void attack(String player) {
        TrackedEntity target = findPlayer(player);
        if (target == null) {
            AffitClient.tell("Игрок '" + player + "' не найден. Он должен быть в поле зрения ботов.");
            return;
        }
        forEachConnected(bot -> {
            bot.moveTarget = player;
            bot.attackTarget = player;
        });
        AffitClient.tell("Боты преследуют " + player + " и атакуют, когда подходят достаточно близко.");
    }

    private TrackedEntity findPlayer(String name) {
        for (TrackedEntity entity : entities.values()) {
            if (name.equalsIgnoreCase(playerNames.get(entity.uuid))) return entity;
        }
        return null;
    }

    private void tickBots() {
        synchronized (this) {
            forEachConnected(bot -> {
                if (bot.moveTarget != null) {
                    TrackedEntity target = findPlayer(bot.moveTarget);
                    if (target == null || !bot.hasPosition) return;
                    double dx = target.x - bot.x;
                    double dz = target.z - bot.z;
                    double distance = Math.hypot(dx, dz);
                    if (distance < 1.4) {
                        bot.moveTarget = null;
                        bot.session.send(new ServerboundPlayerInputPacket(false, false, false, false, false, false, false));
                    } else {
                        double step = Math.min(0.18, distance - 1.2);
                        bot.x += dx / distance * step;
                        bot.z += dz / distance * step;
                        bot.session.send(new ServerboundMovePlayerPosPacket(true, false, bot.x, bot.y, bot.z));
                    }
                }
                if (bot.attackTarget != null && bot.hasPosition) {
                    TrackedEntity target = findPlayer(bot.attackTarget);
                    if (target == null) return;
                    double distance = Math.sqrt(square(target.x - bot.x) + square(target.y - bot.y) + square(target.z - bot.z));
                    long now = System.currentTimeMillis();
                    if (distance <= 4.2 && now - bot.lastAttackAt >= 650) {
                        bot.session.send(new ServerboundInteractPacket(target.entityId, InteractAction.ATTACK, false));
                        bot.lastAttackAt = now;
                    }
                }
            });
        }
    }

    private static double square(double value) { return value * value; }

    synchronized void stop() {
        for (Bot bot : List.copyOf(bots)) {
            try { bot.session.disconnect("Stopped by AffitClient"); } catch (Exception ignored) { }
        }
        bots.clear();
        entities.clear();
        playerNames.clear();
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
        private boolean loggedIn;
        private boolean authAttempted;
        private boolean loginAttempted;
        private int entityId = -1;
        private double x, y, z;
        private boolean hasPosition;
        private String moveTarget, attackTarget;
        private long lastAttackAt;
        private Bot(ClientSession session, String username) {
            this.session = session;
        }
    }

    private static final class TrackedEntity {
        private final UUID uuid;
        private final int entityId;
        private double x, y, z;
        private TrackedEntity(int entityId, UUID uuid, double x, double y, double z) {
            this.uuid = uuid;
            this.entityId = entityId;
            this.x = x; this.y = y; this.z = z;
        }
        private void set(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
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
