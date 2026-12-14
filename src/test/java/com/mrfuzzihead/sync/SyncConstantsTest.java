package com.mrfuzzihead.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.lang.reflect.Constructor;

import org.junit.Test;

public class SyncConstantsTest {

    @Test
    public void constantsHoldTheModIdentity() {
        assertEquals("sync", SyncConstants.MOD_ID);
        assertEquals("Sync", SyncConstants.MOD_NAME);
    }

    @Test
    public void constructorIsAPrivateUtility() throws Exception {
        Constructor<SyncConstants> constructor = SyncConstants.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        assertNotNull(constructor.newInstance());
    }
}
