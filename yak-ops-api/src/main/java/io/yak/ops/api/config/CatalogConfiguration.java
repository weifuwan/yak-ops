package io.yak.ops.api.config;

import io.yak.ops.api.service.ProjectService;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.utils.CodeGenerateUtils;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.repository.impl.RelationalDataSourceStore;
import io.yak.ops.dao.repository.impl.RelationalMetadataStore;
import io.yak.ops.datasource2.core.connector.DataSourceManager;
import io.yak.ops.datasource2.core.connector.ProjectAccess;
import io.yak.ops.datasource2.core.store.DataSourceStore;
import io.yak.ops.meta.api.MetadataService;
import io.yak.ops.meta.api.store.MetadataStore;
import io.yak.ops.meta.core.DataSourceResolver;
import io.yak.ops.meta.core.ManagedDataSourceResolver;
import io.yak.ops.meta.core.MetadataDispatcher;
import io.yak.ops.meta.core.service.impl.MetadataServiceImpl;

import java.nio.file.Paths;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/** 新目录服务独立装配，不替换旧数据源服务，不在启动阶段连接外部数据库。 */
@Configuration(proxyBeanMethods = false)
public class CatalogConfiguration {

    @Bean
    public ProjectAccess catalogProjectAccess(ProjectService projects) {
        return (projectCode, write) -> {
            RequestAttributes request = RequestContextHolder.currentRequestAttributes();
            Object user = request.getAttribute(Constants.SESSION_USER, RequestAttributes.SCOPE_REQUEST);
            if (!(user instanceof User)) {
                throw new SecurityException("未登录");
            }
            User loginUser = (User) user;
            if (write) {
                projects.checkHasProjectWritePermissionThrowException(loginUser, projectCode);
            } else {
                projects.checkProjectAndAuthThrowException(loginUser, projectCode, null);
            }
            return loginUser.getUserName();
        };
    }

    @Bean
    public DataSourceStore catalogDataSourceStore(DataSource database, PlatformTransactionManager transactions,
                                                   @Value("${yak.ops.catalog.key:}") String key) {
        return new RelationalDataSourceStore(new JdbcTemplate(database), new TransactionTemplate(transactions), key);
    }

    @Bean
    public MetadataStore catalogMetadataStore(DataSource database, PlatformTransactionManager transactions) {
        return new RelationalMetadataStore(new JdbcTemplate(database), new TransactionTemplate(transactions));
    }

    @Bean(destroyMethod = "close")
    public DataSourceManager catalogDataSourceManager(DataSourceStore store, ProjectAccess access,
                                                      @Value("${yak.ops.catalog.plugins:}") String plugins) {
        return new DataSourceManager(store, access, CodeGenerateUtils::genCode,
                plugins.trim().isEmpty() ? null : Paths.get(plugins));
    }

    @Bean
    public DataSourceResolver catalogDataSourceResolver(DataSourceManager manager) {
        return new ManagedDataSourceResolver(manager);
    }

    @Bean
    public MetadataService catalogMetadataService(DataSourceManager manager, DataSourceResolver resolver,
                                                   ProjectAccess access, MetadataStore store) {
        return new MetadataServiceImpl(new MetadataDispatcher(manager, resolver, access, store));
    }
}
