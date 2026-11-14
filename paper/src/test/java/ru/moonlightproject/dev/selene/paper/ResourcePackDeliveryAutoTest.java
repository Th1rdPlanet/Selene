package ru.moonlightproject.dev.selene.paper;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ResourcePackDeliveryAutoTest {
    @Test
    void autoHashStartsEmptyAndIsFilledLater() {
        ResourcePackDelivery delivery = ResourcePackDelivery.parse("d69238f2-b7ce-30b0-8262-17cd9490f29d",
            "https://dl.dropboxusercontent.com/scl/fi/x/pack.zip?rlkey=y", "auto", "");
        assertTrue(delivery.autoHash());
        assertNull(delivery.sha1());
        ResourcePackDelivery filled = delivery.withHash(new byte[20]);
        assertFalse(filled.autoHash());
        assertEquals(delivery.url(), filled.url());
    }
}
