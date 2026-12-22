package com.error404.bondhunet.network;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HelloPacketTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private static final String ID = "0b6f1c2e-3d4a-4b5c-8d9e-0f1a2b3c4d5e";

    @Test
    void theBeaconCarriesHowManyPeopleAreOnline() throws Exception {
        HelloPacket sent = new HelloPacket(HelloPacket.TYPE, ID, "Laptop-A", 9000, 42, 7, 8081, null);
        HelloPacket got = mapper.readValue(mapper.writeValueAsBytes(sent), HelloPacket.class);
        assertEquals(7, got.onlineUsers());
        assertEquals(8081, got.webPort());
        assertTrue(got.isValid());
    }

    @Test
    void aBeaconFromAnOlderVersionCountsAsNobodyOnline() throws Exception {
        String old = "{\"type\":\"HELLO\",\"nodeId\":\"" + ID + "\",\"nodeName\":\"Old\",\"tcpPort\":9001,\"messageCount\":3}";
        HelloPacket got = mapper.readValue(old, HelloPacket.class);
        assertEquals(0, got.onlineUsers());
        assertEquals(0, got.webPort());
        assertTrue(got.isValid());
    }
}
