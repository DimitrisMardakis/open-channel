package dev.openchannel.network;

import dev.openchannel.radio.ControllerView;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class ModNetwork {
    private static final String PROTOCOL_VERSION = "11";

    private ModNetwork() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(ModNetwork::registerPayloads);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            java.util.UUID id = event.getEntity().getUUID();
            RadioPayloads.RATE_LIMITER.forget(id);
            ControllerPayloads.RATE_LIMITER.forget(id);
            TransmitterPayloads.RATE_LIMITER.forget(id);
            dev.openchannel.radio.ControllerWindow.close(id);
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            RadioPayloads.RATE_LIMITER.clear();
            ControllerPayloads.RATE_LIMITER.clear();
            TransmitterPayloads.RATE_LIMITER.clear();
            dev.openchannel.radio.ControllerWindow.clear();
        });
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
                .playToServer(ControllerPayloads.Bind.TYPE, ControllerPayloads.Bind.STREAM_CODEC,
                        ControllerPayloads.Bind::handle)
                .playToServer(ControllerPayloads.Clear.TYPE, ControllerPayloads.Clear.STREAM_CODEC,
                        ControllerPayloads.Clear::handle)
                .playToServer(ControllerPayloads.SetMode.TYPE, ControllerPayloads.SetMode.STREAM_CODEC,
                        ControllerPayloads.SetMode::handle)
                .playToServer(ControllerPayloads.Rename.TYPE, ControllerPayloads.Rename.STREAM_CODEC,
                        ControllerPayloads.Rename::handle)
                .playToServer(ControllerPayloads.PutFrequency.TYPE, ControllerPayloads.PutFrequency.STREAM_CODEC,
                        ControllerPayloads.PutFrequency::handle)
                .playToServer(ControllerPayloads.RemoveFrequency.TYPE,
                        ControllerPayloads.RemoveFrequency.STREAM_CODEC, ControllerPayloads.RemoveFrequency::handle)
                .playToServer(ControllerPayloads.BlockFrequency.TYPE, ControllerPayloads.BlockFrequency.STREAM_CODEC,
                        ControllerPayloads.BlockFrequency::handle)
                .playToServer(ControllerPayloads.SetEverything.TYPE, ControllerPayloads.SetEverything.STREAM_CODEC,
                        ControllerPayloads.SetEverything::handle)
                .playToServer(ControllerPayloads.SetKey.TYPE, ControllerPayloads.SetKey.STREAM_CODEC,
                        ControllerPayloads.SetKey::handle)
                .playToServer(ControllerPayloads.SetLocked.TYPE, ControllerPayloads.SetLocked.STREAM_CODEC,
                        ControllerPayloads.SetLocked::handle)
                .playToServer(ControllerPayloads.CheckStructure.TYPE, ControllerPayloads.CheckStructure.STREAM_CODEC,
                        ControllerPayloads.CheckStructure::handle)
                .playToServer(ControllerPayloads.CloseWindow.TYPE, ControllerPayloads.CloseWindow.STREAM_CODEC,
                        ControllerPayloads.CloseWindow::handle)
                .playToClient(ControllerView.TYPE, ControllerView.STREAM_CODEC, ControllerView::handle)
                .playToServer(TransmitterPayloads.Open.TYPE, TransmitterPayloads.Open.STREAM_CODEC,
                        TransmitterPayloads.Open::handle)
                .playToServer(TransmitterPayloads.Bind.TYPE, TransmitterPayloads.Bind.STREAM_CODEC,
                        TransmitterPayloads.Bind::handle)
                .playToServer(TransmitterPayloads.Clear.TYPE, TransmitterPayloads.Clear.STREAM_CODEC,
                        TransmitterPayloads.Clear::handle)
                .playToClient(TransmitterPayloads.View.TYPE, TransmitterPayloads.View.STREAM_CODEC,
                        TransmitterPayloads.View::handle);
    }
}
