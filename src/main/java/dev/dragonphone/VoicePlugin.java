package dev.dragonphone;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.ClientVoicechatConnectionEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;

public class VoicePlugin implements VoicechatPlugin {
    public static VoicechatServerApi api;
    /** True while this player is connected to the server's voice chat. */
    public static volatile boolean connected;

    @Override
    public String getPluginId() {
        return "dragonphone";
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, event -> api = event.getVoicechat());
        registration.registerEvent(ClientVoicechatConnectionEvent.class, event -> connected = event.isConnected());
    }
}
