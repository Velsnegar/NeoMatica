package com.github.lunatrius.schematica.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClientConfigTest {
    @Test
    void schematicDirectoryMustBeAPath() {
        assertTrue(ClientConfig.isPath("./schematics"));
        assertFalse(ClientConfig.isPath("bad\0name"));
    }
}
