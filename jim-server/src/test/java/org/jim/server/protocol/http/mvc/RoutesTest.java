package org.jim.server.protocol.http.mvc;

import org.junit.Test;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class RoutesTest {

    @Test
    public void builtInOperationalRoutesAreRegistered() {
        Routes routes = new Routes(new String[]{"org.jim.server.protocol.http.api"});

        assertTrue(routes.pathMethodMap.containsKey("/api/health"));
        assertTrue(routes.pathMethodMap.containsKey("/api/admin/metrics"));
        assertTrue(routes.pathMethodMap.containsKey("/api/admin/prometheus"));
        assertNotNull(routes.methodBeanMap.get(routes.pathMethodMap.get("/api/admin/prometheus")));
    }
}
