package com.github.lunatrius.schematica.client;

import com.github.lunatrius.schematica.Schematica;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.TreeMap;
import java.util.function.Consumer;

/** A small file with something for each schematic. A file that cannot be read is kept as a copy, never lost. */
final class JsonStore<V> {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final TypeToken<TreeMap<String, V>> type;

    JsonStore(final Path file, final TypeToken<TreeMap<String, V>> type) {
        this.file = file;
        this.type = type;
    }

    synchronized TreeMap<String, V> read() {
        try {
            return readFile();
        } catch (final IOException e) {
            Schematica.LOGGER.error("Cannot read {}", this.file, e);
            return new TreeMap<>();
        }
    }

    synchronized void change(final Consumer<TreeMap<String, V>> change) {
        try {
            final TreeMap<String, V> all = readFile();
            change.accept(all);
            // Written beside it first, so that a crash cannot leave half a file.
            final Path temporary = beside(".tmp");
            Files.writeString(temporary, GSON.toJson(all, this.type.getType()));
            Files.move(temporary, this.file, StandardCopyOption.REPLACE_EXISTING);
        } catch (final IOException e) {
            Schematica.LOGGER.error("Cannot save {}", this.file, e);
        }
    }

    private TreeMap<String, V> readFile() throws IOException {
        if (!Files.exists(this.file)) {
            return new TreeMap<>();
        }
        try {
            final TreeMap<String, V> all = GSON.fromJson(Files.readString(this.file), this.type);
            if (all != null) {
                return all;
            }
        } catch (final JsonParseException | CharacterCodingException e) {
            final Path copy = beside(".bak");
            Schematica.LOGGER.error("{} is damaged. It is kept as {}", this.file, copy, e);
            Files.move(this.file, copy, StandardCopyOption.REPLACE_EXISTING);
        }
        return new TreeMap<>();
    }

    private Path beside(final String ending) {
        return this.file.resolveSibling(this.file.getFileName() + ending);
    }
}
