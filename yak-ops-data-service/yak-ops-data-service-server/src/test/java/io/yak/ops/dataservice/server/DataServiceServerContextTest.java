package io.yak.ops.dataservice.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.yak.ops.common.model.Server;
import io.yak.ops.registry.api.RegistryClient;
import io.yak.ops.registry.api.enums.RegistryNodeType;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Collections;
import java.util.List;

@SpringBootTest(classes = DataServiceServer.class, properties = {
        "spring.profiles.active=h2",
        "spring.datasource.url=jdbc:h2:mem:ds-server-context;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=true;",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:sql/yak-ops_h2.sql",
        "registry.type=jdbc",
        "data-service.rpc-port=50962",
        "server.port=0"
})
class DataServiceServerContextTest {

    @Autowired
    private RegistryClient registryClient;

    @Test
    void contextLoadsAndRegistersDataServiceNode() throws Exception {
        List<Server> servers = Collections.emptyList();
        long deadline = System.currentTimeMillis() + 5_000L;
        while (System.currentTimeMillis() < deadline) {
            servers = registryClient.getServerList(RegistryNodeType.DATA_SERVICE_SERVER);
            if (!servers.isEmpty()) {
                break;
            }
            Thread.sleep(100L);
        }
        assertFalse(servers.isEmpty());
        assertEquals(50962, servers.get(0).getPort());
    }
}
