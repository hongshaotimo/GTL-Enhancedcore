package com.gtl.schemtool;

import com.google.gson.Gson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Reuses SchemTool's validated Sponge/NBT reader for the megastructure import. */
public final class SchematicSnapshot {
    public static void main(String[] args) throws Exception {
        var file = NbtCodec.readSchem(args[0]);
        var schematic = SchematicModel.parse(file.schematic);
        var gson = new Gson();
        var snapshot = gson.toJsonTree(schematic).getAsJsonObject();
        snapshot.addProperty("sourceSha256", HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of(args[0])))));
        Files.writeString(Path.of(args[1]), gson.toJson(snapshot));
    }
}
