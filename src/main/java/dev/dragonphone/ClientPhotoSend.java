package dev.dragonphone;

import net.minecraft.resources.Identifier;

import java.util.Base64;

/** Sends a sharp photo to a friend in one packet. */
final class ClientPhotoSend {
    static void go(String to, byte[] jpeg) {
        PhoneClient.send("photo", to, Base64.getEncoder().encodeToString(jpeg));
        Identifier mine = Pictures.localCopy(jpeg);
        if (mine != null) PhoneClient.chat(to).add(new PhoneClient.Message(true, "Photo", mine));
        PhoneClient.popup("Photo sent");
    }
}
