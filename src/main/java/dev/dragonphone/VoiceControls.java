package dev.dragonphone;

/** Mute and speaker buttons, using Simple Voice Chat's own switches. */
public final class VoiceControls {
    private static final String MANAGER = "de.maxhenkel.voicechat.voice.client.ClientManager";

    public static boolean muted() {
        return read("isMuted");
    }

    public static boolean deafened() {
        return read("isDisabled");
    }

    public static void toggleMute() {
        write("setMuted", !muted());
    }

    public static void toggleSpeaker() {
        write("setDisabled", !deafened());
    }

    private static Object state() throws ReflectiveOperationException {
        return Class.forName(MANAGER).getMethod("getPlayerStateManager").invoke(null);
    }

    private static boolean read(String method) {
        try {
            Object state = state();
            return (Boolean) state.getClass().getMethod(method).invoke(state);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static void write(String method, boolean value) {
        try {
            Object state = state();
            state.getClass().getMethod(method, boolean.class).invoke(state, value);
        } catch (ReflectiveOperationException e) {
            PhoneClient.popup("This voice chat version can't do that");
        }
    }
}
