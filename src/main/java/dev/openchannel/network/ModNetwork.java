package dev.openchannel.network;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class ModNetwork {
    private static final String PROTOCOL_VERSION = "39";

    private ModNetwork() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(ModNetwork::registerPayloads);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            java.util.UUID id = event.getEntity().getUUID();
            RadioPayloads.RATE_LIMITER.forget(id);
            ControlPayload.RATE_LIMITER.forget(id);
            AimPayload.forget(id);
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            RadioPayloads.RATE_LIMITER.clear();
            ControlPayload.RATE_LIMITER.clear();
            AimPayload.clear();
        });
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        dev.openchannel.draft.DraftPayloads.register(event.registrar(PROTOCOL_VERSION));
        event.registrar(PROTOCOL_VERSION)
                .playToServer(AimPayload.TYPE, AimPayload.STREAM_CODEC, AimPayload::handle)
                .playToServer(RadioPayloads.SetFrequency.TYPE, RadioPayloads.SetFrequency.STREAM_CODEC,
                        RadioPayloads.SetFrequency::handle)
                .playToServer(RadioPayloads.Step.TYPE, RadioPayloads.Step.STREAM_CODEC, RadioPayloads.Step::handle)
                .playToServer(RadioPayloads.SetPreset.TYPE, RadioPayloads.SetPreset.STREAM_CODEC,
                        RadioPayloads.SetPreset::handle)
                .playToServer(RadioPayloads.NextPreset.TYPE, RadioPayloads.NextPreset.STREAM_CODEC,
                        RadioPayloads.NextPreset::handle)
                .playToServer(RadioPayloads.SetPower.TYPE, RadioPayloads.SetPower.STREAM_CODEC,
                        RadioPayloads.SetPower::handle)
                .playToServer(RadioPayloads.UseControl.TYPE, RadioPayloads.UseControl.STREAM_CODEC,
                        RadioPayloads.UseControl::handle)
                .playToServer(RadioPayloads.SetCode.TYPE, RadioPayloads.SetCode.STREAM_CODEC, RadioPayloads.SetCode::handle)
                .playToServer(RadioPayloads.AskCode.TYPE, RadioPayloads.AskCode.STREAM_CODEC, RadioPayloads.AskCode::handle)
                .playToServer(RadioPayloads.UseRsaKey.TYPE, RadioPayloads.UseRsaKey.STREAM_CODEC,
                        RadioPayloads.UseRsaKey::handle)
                .playToClient(RadioPayloads.ShowCode.TYPE, RadioPayloads.ShowCode.STREAM_CODEC,
                        RadioPayloads.ShowCode::handle)
                .playToClient(WheelsPayload.TYPE, WheelsPayload.STREAM_CODEC, WheelsPayload::handle)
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
                .playToClient(dev.openchannel.station.StationPanel.TYPE,
                        dev.openchannel.station.StationPanel.STREAM_CODEC, dev.openchannel.station.StationPanel::handle)
                .playToClient(dev.openchannel.station.StationView.TYPE, dev.openchannel.station.StationView.STREAM_CODEC,
                        dev.openchannel.station.StationView::handle)
                .playToClient(SignalPitchPayload.TYPE, SignalPitchPayload.STREAM_CODEC, SignalPitchPayload::handle)
                .playToClient(SignalAudioPayload.TYPE, SignalAudioPayload.STREAM_CODEC, SignalAudioPayload::handle)
                .playToClient(SignalFilterPayload.TYPE, SignalFilterPayload.STREAM_CODEC, SignalFilterPayload::handle)
                .playToClient(LampPayload.TYPE, LampPayload.STREAM_CODEC, LampPayload::handle)
                .playToServer(ControlPayload.TYPE, ControlPayload.STREAM_CODEC, ControlPayload::handle)
                .playToServer(CableColourPayload.TYPE, CableColourPayload.STREAM_CODEC, CableColourPayload::handle)
                .playToClient(ReadoutPayload.TYPE, ReadoutPayload.STREAM_CODEC, ReadoutPayload::handle)
                .playToServer(LabelPayload.TYPE, LabelPayload.STREAM_CODEC, LabelPayload::handle);
    }
}
