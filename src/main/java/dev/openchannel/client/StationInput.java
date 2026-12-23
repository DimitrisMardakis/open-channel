package dev.openchannel.client;

import dev.openchannel.network.LabelPayload;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.station.Links;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationFront;
import dev.openchannel.station.StationPanel;
import dev.openchannel.station.StationPayloads;
import dev.openchannel.station.StationView;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

final class StationInput {
    private StationInput() {}

    static boolean opens(Minecraft minecraft, Controls.Place place, Controls.Found found, boolean sneaking) {
        Control control = found.control();
        if (control == StationFront.NAME) {
            LabelScreen.open(place, control.name(), Station.NAME_LIMIT, found.station().stationName(),
                    text -> PacketDistributor.sendToServer(new LabelPayload(place, text)));
            return true;
        }
        StationPanel panel = found.station().panel();
        if (control == StationFront.SCREEN) {
            if (sneaking) PacketDistributor.sendToServer(new StationPayloads.Peek(place.rack()));
            else if (panel != null) addLink(minecraft, place, panel.view());
            return true;
        }
        if (control.kind() != Control.Kind.SLOT) return false;
        if (panel != null) openFolder(minecraft, panel.view());
        return true;
    }

    private static void addLink(Minecraft minecraft, Controls.Place place, StationView view) {
        if (!view.on()) {
            Controls.refuse(minecraft.player, Component.translatable("message.openchannel.station_is_off"));
        } else if (!view.mayAddLinks()) {
            Controls.refuse(minecraft.player, Component.translatable("screen.openchannel.station_link_operators_short"));
        } else {
            LabelScreen.open(place, StationFront.SCREEN.name(), Links.URL_LIMIT, "", text -> {
                if (!text.isBlank()) PacketDistributor.sendToServer(new StationPayloads.AddLink(view.at(), text.strip(), false));
            });
        }
    }

    private static void openFolder(Minecraft minecraft, StationView view) {
        try {
            Path folder = Path.of(view.folder());
            if (!view.folder().isBlank() && Files.isDirectory(folder)) {
                Util.getPlatform().openFile(folder.toFile());
                return;
            }
        } catch (InvalidPathException ignored) {
        }
        Controls.refuse(minecraft.player, Component.translatable(view.mayAddLinks()
                ? "screen.openchannel.station_folder_elsewhere" : "screen.openchannel.station_folder_operators"));
    }
}
