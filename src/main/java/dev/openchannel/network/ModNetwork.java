package dev.openchannel.network;

import dev.openchannel.radio.AntennaView;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class ModNetwork {
    private static final String PROTOCOL_VERSION = "8";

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
                .playToServer(AntennaPayloads.PutFrequency.TYPE, AntennaPayloads.PutFrequency.STREAM_CODEC,
                        AntennaPayloads.PutFrequency::handle)
                .playToServer(AntennaPayloads.RemoveFrequency.TYPE, AntennaPayloads.RemoveFrequency.STREAM_CODEC,
                        AntennaPayloads.RemoveFrequency::handle)
                .playToServer(AntennaPayloads.BlockFrequency.TYPE, AntennaPayloads.BlockFrequency.STREAM_CODEC,
                        AntennaPayloads.BlockFrequency::handle)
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
                .playToServer(dev.openchannel.station.StationPayloads.Apply.TYPE,
                        dev.openchannel.station.StationPayloads.Apply.STREAM_CODEC,
                        dev.openchannel.station.StationPayloads.Apply::handle)
                .playToServer(dev.openchannel.station.StationPayloads.Control.TYPE,
                        dev.openchannel.station.StationPayloads.Control.STREAM_CODEC,
                        dev.openchannel.station.StationPayloads.Control::handle)
                .playToServer(dev.openchannel.station.StationPayloads.Skip.TYPE,
                        dev.openchannel.station.StationPayloads.Skip.STREAM_CODEC,
                        dev.openchannel.station.StationPayloads.Skip::handle)
                .playToServer(dev.openchannel.station.StationPayloads.Mode.TYPE,
                        dev.openchannel.station.StationPayloads.Mode.STREAM_CODEC,
                        dev.openchannel.station.StationPayloads.Mode::handle)
                .playToServer(dev.openchannel.station.StationPayloads.AddLink.TYPE,
                        dev.openchannel.station.StationPayloads.AddLink.STREAM_CODEC,
                        dev.openchannel.station.StationPayloads.AddLink::handle)
                .playToServer(dev.openchannel.station.StationPayloads.RemoveLink.TYPE,
                        dev.openchannel.station.StationPayloads.RemoveLink.STREAM_CODEC,
                        dev.openchannel.station.StationPayloads.RemoveLink::handle)
                .playToServer(dev.openchannel.station.StationPayloads.Peek.TYPE,
                        dev.openchannel.station.StationPayloads.Peek.STREAM_CODEC,
                        dev.openchannel.station.StationPayloads.Peek::handle)
                .playToClient(dev.openchannel.station.StationView.TYPE, dev.openchannel.station.StationView.STREAM_CODEC,
                        dev.openchannel.station.StationView::handle)
                .playToClient(SignalPitchPayload.TYPE, SignalPitchPayload.STREAM_CODEC, SignalPitchPayload::handle)
                .playToClient(SignalAudioPayload.TYPE, SignalAudioPayload.STREAM_CODEC, SignalAudioPayload::handle)
                .playToClient(SignalFilterPayload.TYPE, SignalFilterPayload.STREAM_CODEC, SignalFilterPayload::handle)
                .playToClient(AntennaView.TYPE, AntennaView.STREAM_CODEC, AntennaView::handle);
    }
}
