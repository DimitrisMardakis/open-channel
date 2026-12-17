package dev.openchannel.network;

import dev.openchannel.radio.AntennaView;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class ModNetwork {
    private static final String PROTOCOL_VERSION = "4";

    private ModNetwork() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(ModNetwork::registerPayloads);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event ->
                RadioPayloads.RATE_LIMITER.forget(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> RadioPayloads.RATE_LIMITER.clear());
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(PROTOCOL_VERSION)
                .playToServer(RadioPayloads.SetFrequency.TYPE, RadioPayloads.SetFrequency.STREAM_CODEC,
                        RadioPayloads.SetFrequency::handle)
                .playToServer(RadioPayloads.Step.TYPE, RadioPayloads.Step.STREAM_CODEC, RadioPayloads.Step::handle)
                .playToServer(RadioPayloads.SetPreset.TYPE, RadioPayloads.SetPreset.STREAM_CODEC,
                        RadioPayloads.SetPreset::handle)
                .playToServer(RadioPayloads.NextPreset.TYPE, RadioPayloads.NextPreset.STREAM_CODEC,
                        RadioPayloads.NextPreset::handle)
                .playToServer(RadioPayloads.SetPower.TYPE, RadioPayloads.SetPower.STREAM_CODEC,
                        RadioPayloads.SetPower::handle)
                .playToServer(AntennaPayloads.SetMode.TYPE, AntennaPayloads.SetMode.STREAM_CODEC,
                        AntennaPayloads.SetMode::handle)
                .playToServer(AntennaPayloads.Rename.TYPE, AntennaPayloads.Rename.STREAM_CODEC,
                        AntennaPayloads.Rename::handle)
                .playToServer(AntennaPayloads.ToggleFrequency.TYPE, AntennaPayloads.ToggleFrequency.STREAM_CODEC,
                        AntennaPayloads.ToggleFrequency::handle)
                .playToServer(AntennaPayloads.SetEverything.TYPE, AntennaPayloads.SetEverything.STREAM_CODEC,
                        AntennaPayloads.SetEverything::handle)
                .playToServer(AntennaPayloads.SetKey.TYPE, AntennaPayloads.SetKey.STREAM_CODEC,
                        AntennaPayloads.SetKey::handle)
                .playToServer(AntennaPayloads.SetLocked.TYPE, AntennaPayloads.SetLocked.STREAM_CODEC,
                        AntennaPayloads.SetLocked::handle)
                .playToServer(AntennaPayloads.CheckStructure.TYPE, AntennaPayloads.CheckStructure.STREAM_CODEC,
                        AntennaPayloads.CheckStructure::handle)
                .playToServer(AntennaPayloads.SetAim.TYPE, AntennaPayloads.SetAim.STREAM_CODEC,
                        AntennaPayloads.SetAim::handle)
                .playToServer(AntennaPayloads.CloseWindow.TYPE, AntennaPayloads.CloseWindow.STREAM_CODEC,
                        AntennaPayloads.CloseWindow::handle)
                .playToClient(SignalPayload.TYPE, SignalPayload.STREAM_CODEC, SignalPayload::handle)
                .playToClient(AntennaView.TYPE, AntennaView.STREAM_CODEC, AntennaView::handle);
    }
}
