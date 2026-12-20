package com.soulssmp;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.EnumWrappers;
import com.comphenix.protocol.wrappers.PlayerInfoData;
import com.comphenix.protocol.wrappers.WrappedGameProfile;
import com.comphenix.protocol.wrappers.WrappedSignedProperty;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The ProtocolLib half of {@link ProfileMask}. It rewrites the name and skin inside outgoing PLAYER_INFO
 * (add-player) packets, per receiving player, and nothing else. The player's UUID is kept, so the client still
 * links the entry to the real entity.
 *
 * Only loaded when ProtocolLib is present. PlayerInfoData's constructor changed between ProtocolLib versions, so the
 * copy of an entry is built by matching constructor parameters by type instead of calling one fixed signature.
 */
final class ProtocolMask {
    private final SoulsPlugin plugin;
    private final ProfileMask mask;
    private boolean warned;

    ProtocolMask(SoulsPlugin plugin, ProfileMask mask) { this.plugin = plugin; this.mask = mask; }

    void install() {
        ProtocolLibrary.getProtocolManager().addPacketListener(new PacketAdapter(plugin, ListenerPriority.HIGH, PacketType.Play.Server.PLAYER_INFO) {
            @Override public void onPacketSending(PacketEvent event) {
                try {
                    rewrite(event);
                } catch (Throwable t) {
                    if (!warned) { warned = true; plugin.getLogger().warning("Skin/name mask could not rewrite a packet: " + t); }
                }
            }
        });
    }

    void remove() { ProtocolLibrary.getProtocolManager().removePacketListeners(plugin); }

    private void rewrite(PacketEvent event) throws Exception {
        PacketContainer packet = event.getPacket();
        Set<EnumWrappers.PlayerInfoAction> actions = packet.getPlayerInfoActions().read(0);
        if (actions == null || !actions.contains(EnumWrappers.PlayerInfoAction.ADD_PLAYER)) return;
        UUID viewer = event.getPlayer().getUniqueId();
        List<PlayerInfoData> in = packet.getPlayerInfoDataLists().read(1);
        if (in == null || in.isEmpty()) return;
        List<PlayerInfoData> out = new ArrayList<>(in.size());
        boolean changed = false;
        for (PlayerInfoData data : in) {
            UUID id = data.getProfile().getUUID();
            ProfileMask.Fake fake = mask.resolve(viewer, id);
            if (fake == null) { out.add(data); continue; }
            WrappedGameProfile profile = new WrappedGameProfile(id, fake.name());
            if (fake.texture() != null && !fake.texture().isEmpty()) {
                profile.getProperties().put("textures", WrappedSignedProperty.fromValues("textures", fake.texture(),
                        fake.signature() == null || fake.signature().isEmpty() ? null : fake.signature()));
            }
            out.add(copy(data, profile));
            changed = true;
        }
        if (changed) packet.getPlayerInfoDataLists().write(1, out);
    }

    /** A copy of the entry with another profile, whatever constructor this ProtocolLib version has. */
    private PlayerInfoData copy(PlayerInfoData old, WrappedGameProfile profile) throws Exception {
        Constructor<?> best = null;
        for (Constructor<?> c : PlayerInfoData.class.getConstructors()) {
            if (best == null || c.getParameterCount() > best.getParameterCount()) best = c;
        }
        if (best == null) throw new IllegalStateException("no PlayerInfoData constructor");
        Class<?>[] types = best.getParameterTypes();
        Object[] args = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            Class<?> t = types[i];
            if (t == UUID.class) args[i] = profile.getUUID();
            else if (t == WrappedGameProfile.class) args[i] = profile;
            else if (t == int.class) args[i] = call(old, "getLatency", 0);
            else if (t == boolean.class) args[i] = call(old, "isListed", true);
            else args[i] = firstGetterOf(old, t);
        }
        return (PlayerInfoData) best.newInstance(args);
    }

    private Object call(Object o, String name, Object fallback) {
        try { return o.getClass().getMethod(name).invoke(o); } catch (Exception e) { return fallback; }
    }

    private Object firstGetterOf(Object o, Class<?> type) {
        for (Method m : o.getClass().getMethods()) {
            if (m.getParameterCount() == 0 && type.isAssignableFrom(m.getReturnType()) && m.getDeclaringClass() != Object.class) {
                try { return m.invoke(o); } catch (Exception ignored) { }
            }
        }
        return null;
    }
}
