package dev.openchannel.block;

import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.RadioFront;
import dev.openchannel.radio.ScrambleSeal;
import dev.openchannel.world.BlockAnchor;
import dev.openchannel.world.BlockAnchors;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.signal.MotionTracker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BlockRadioRegistry {
    private static final Map<UUID, RadioBlockEntity> BY_ID = new HashMap<>();
    private static final Map<UUID, Float> VOLUMES = new ConcurrentHashMap<>();
    private static final List<RadioBlockEntity> PENDING_CHANGES = new ArrayList<>();

    private BlockRadioRegistry() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            BY_ID.clear();
            VOLUMES.clear();
            PENDING_CHANGES.clear();
        });
    }

    static void register(RadioBlockEntity radio) {
        UUID id = radio.radioId();
        RadioBlockEntity holder = id == null ? null : BY_ID.get(id);
        if (id == null || (holder != null && holder != radio && !holder.isRemoved())) {
            radio.assignNewId();
            PENDING_CHANGES.add(radio);
        }
        BY_ID.put(radio.radioId(), radio);
        volumeChanged(radio);
    }

    static void volumeChanged(RadioBlockEntity radio) {
        UUID id = radio.radioId();
        if (id != null && BY_ID.get(id) == radio) VOLUMES.put(id, (float) radio.volumeSteps() / RadioFront.VOLUME_STEPS);
    }

    public static float volumeOf(UUID id) {
        return VOLUMES.getOrDefault(id, 1f);
    }

    static void unregister(RadioBlockEntity radio) {
        UUID id = radio.radioId();
        if (id != null && BY_ID.remove(id, radio)) VOLUMES.remove(id);
    }

    public static void tick() {
        if (PENDING_CHANGES.isEmpty()) return;
        for (RadioBlockEntity radio : PENDING_CHANGES) {
            if (!radio.isRemoved()) radio.flushChange();
        }
        PENDING_CHANGES.clear();
    }

    @Nullable
    public static RadioBlockEntity get(UUID id) {
        return BY_ID.get(id);
    }

    public static int size() {
        return BY_ID.size();
    }

    public static List<RadioDevice> devices(FrequencyBand band) {
        BlockAnchor anchor = BlockAnchors.current();
        List<RadioDevice> devices = new ArrayList<>();
        for (RadioBlockEntity radio : BY_ID.values()) {
            if (radio.isRemoved() || !radio.isOn() || !(radio.getLevel() instanceof ServerLevel level)) continue;
            Vec3 where = anchor.worldPosition(level, radio.getBlockPos());
            if (where == null) continue;
            Vec3 velocity = MotionTracker.velocity(radio.radioId(), level.dimension(), where);
            devices.add(new RadioDevice(radio.radioId(), null, level.dimension(), where,
                    band.clamp(radio.storedFrequency()), false, true, 0.0, velocity,
                    ScrambleSeal.of(level.getServer()).open(radio.sealedCode()), volumeOf(radio.radioId())));
        }
        return devices;
    }
}
