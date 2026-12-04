package io.yak.ops.api.service;

import static io.yak.ops.api.AssertionsHelper.assertDoesNotThrow;
import static io.yak.ops.api.AssertionsHelper.assertThrowsServiceException;
import static io.yak.ops.api.constants.ApiFuncIdentificationConstant.DATASOURCE;
import static org.mockito.Mockito.when;

import io.yak.ops.api.enums.Status;
import io.yak.ops.api.permission.ResourcePermissionCheckService;
import io.yak.ops.api.service.impl.BaseServiceImpl;
import io.yak.ops.api.service.impl.DataSourceServiceImpl;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataSourceSimpleInfoVO;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.enums.AuthorizationType;
import io.yak.ops.common.enums.UserType;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.common.utils.PropertyUtils;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.DataSourceUserDao;
import io.yak.ops.plugin.datasource.api.constants.DataSourceConstants;
import io.yak.ops.plugin.datasource.api.datasource.BaseDataSourceParamDTO;
import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.plugin.DataSourceClientProvider;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.plugin.datasource.mysql.param.MySQLConnectionParam;
import io.yak.ops.plugin.datasource.mysql.param.MySQLDataSourceParamDTO;
import io.yak.ops.plugin.datasource.oracle.param.OracleDataSourceParamDTO;
import io.yak.ops.plugin.datasource.postgresql.param.PostgreSQLDataSourceParamDTO;
import io.yak.ops.spi.datasource.ConnectionParam;
import io.yak.ops.spi.enums.DbConnectType;
import io.yak.ops.spi.enums.DbType;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutionException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@ExtendWith(MockitoExtension.class)
public class DataSourceServiceTest {

    private static final Logger baseServiceLogger = LoggerFactory.getLogger(BaseServiceImpl.class);
    private static final Logger logger = LoggerFactory.getLogger(DataSourceServiceTest.class);
    private static final Logger dataSourceServiceLogger = LoggerFactory.getLogger(DataSourceServiceImpl.class);
    private static final long PROJECT_CODE = 123456789L;

    @InjectMocks
    private DataSourceServiceImpl dataSourceService;

    @Mock
    private DataSourceDao dataSourceDao;

    @Mock
    private DataSourceUserDao datasourceUserDao;

    @Mock
    private ProjectService projectService;

    @Mock
    private ResourcePermissionCheckService resourcePermissionCheckService;

    @Mock
    private IPage<DataSource> dataSourceList;

    private String randomStringWithLengthN(int n) {
        byte[] bitArray = new byte[n];
        new Random().nextBytes(bitArray);
        return new String(bitArray, StandardCharsets.UTF_8);
    }

    private void passResourcePermissionCheckService() {
        when(resourcePermissionCheckService.operationPermissionCheck(Mockito.any(), Mockito.anyInt(),
                Mockito.anyString(), Mockito.any())).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(Mockito.any(), Mockito.any(),
                Mockito.anyInt(), Mockito.any())).thenReturn(true);
    }

    @Test
    public void createDataSourceTest() throws ExecutionException {
        User loginUser = getAdminUser();
        String dataSourceName = "dataSource01";
        String dataSourceDesc = "test dataSource";

        PostgreSQLDataSourceParamDTO postgreSqlDatasourceParam = new PostgreSQLDataSourceParamDTO();
        postgreSqlDatasourceParam.setDatabase(dataSourceName);
        postgreSqlDatasourceParam.setNote(dataSourceDesc);
        postgreSqlDatasourceParam.setHost("172.16.133.200");
        postgreSqlDatasourceParam.setPort(5432);
        postgreSqlDatasourceParam.setDatabase("yak-ops");
        postgreSqlDatasourceParam.setUserName("postgres");
        postgreSqlDatasourceParam.setPassword("");
        postgreSqlDatasourceParam.setName(dataSourceName);

        // USER_NO_OPERATION_PERM
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> dataSourceService.createDataSource(loginUser, PROJECT_CODE, postgreSqlDatasourceParam));

        // DATASOURCE_EXIST
        passResourcePermissionCheckService();
        when(dataSourceDao.existsByProjectCodeAndName(PROJECT_CODE, dataSourceName.trim(), null)).thenReturn(true);

        // DATASOURCE_EXIST
        assertThrowsServiceException(Status.DATASOURCE_EXIST,
                () -> dataSourceService.createDataSource(loginUser, PROJECT_CODE, postgreSqlDatasourceParam));

        try (
                MockedStatic<DataSourceClientProvider> mockedStaticDataSourceClientProvider =
                        Mockito.mockStatic(DataSourceClientProvider.class)) {

            when(dataSourceDao.existsByProjectCodeAndName(PROJECT_CODE, dataSourceName.trim(), null)).thenReturn(false);

            // DESCRIPTION TOO LONG
            postgreSqlDatasourceParam.setNote(randomStringWithLengthN(512));
            assertThrowsServiceException(Status.DESCRIPTION_TOO_LONG_ERROR,
                    () -> dataSourceService.createDataSource(loginUser, PROJECT_CODE, postgreSqlDatasourceParam));
            postgreSqlDatasourceParam.setNote(dataSourceDesc);

            // SUCCESS
            assertDoesNotThrow(
                    () -> dataSourceService.createDataSource(loginUser, PROJECT_CODE, postgreSqlDatasourceParam));
            Mockito.verify(dataSourceDao).insert(Mockito.argThat(source -> source.getProjectCode() == PROJECT_CODE));

            // Duplicated Key Exception
            when(dataSourceDao.insert(Mockito.any(DataSource.class))).thenThrow(DuplicateKeyException.class);
            assertThrowsServiceException(Status.DATASOURCE_EXIST,
                    () -> dataSourceService.createDataSource(loginUser, PROJECT_CODE, postgreSqlDatasourceParam));
        }
    }

    @Test
    public void updateDataSourceTest() {
        User loginUser = getAdminUser();

        int dataSourceId = 12;
        String dataSourceName = "dataSource01";
        String dataSourceDesc = "test dataSource";
        String dataSourceUpdateName = "dataSource01-update";

        PostgreSQLDataSourceParamDTO postgreSqlDatasourceParam = new PostgreSQLDataSourceParamDTO();
        postgreSqlDatasourceParam.setId(dataSourceId);
        postgreSqlDatasourceParam.setDatabase(dataSourceName);
        postgreSqlDatasourceParam.setNote(dataSourceDesc);
        postgreSqlDatasourceParam.setHost("172.16.133.200");
        postgreSqlDatasourceParam.setPort(5432);
        postgreSqlDatasourceParam.setDatabase("yak-ops");
        postgreSqlDatasourceParam.setUserName("postgres");
        postgreSqlDatasourceParam.setPassword("");
        postgreSqlDatasourceParam.setName(dataSourceUpdateName);

        // RESOURCE_NOT_EXIST
        when(dataSourceDao.queryById(dataSourceId)).thenReturn(null);
        assertThrowsServiceException(Status.RESOURCE_NOT_EXIST,
                () -> dataSourceService.updateDataSource(loginUser, postgreSqlDatasourceParam));

        // USER_NO_OPERATION_PERM
        DataSource dataSource = new DataSource();
        dataSource.setUserId(0);
        when(dataSourceDao.queryById(dataSourceId)).thenReturn(dataSource);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> dataSourceService.updateDataSource(loginUser, postgreSqlDatasourceParam));

        // DATASOURCE_EXIST
        dataSource.setName(dataSourceName);
        dataSource.setType(DbType.POSTGRESQL);
        dataSource.setConnectionParams(
                JSONUtils.toJsonString(DataSourceUtils.buildConnectionParams(postgreSqlDatasourceParam)));

        DataSource anotherDataSource = new DataSource();
        anotherDataSource.setName(dataSourceUpdateName);
        List<DataSource> dataSourceList = new ArrayList<>();
        dataSourceList.add(anotherDataSource);
        when(dataSourceDao.queryById(dataSourceId)).thenReturn(dataSource);
        when(dataSourceDao.queryDataSourceByName(postgreSqlDatasourceParam.getName()))
                .thenReturn(dataSourceList);
        passResourcePermissionCheckService();
        assertThrowsServiceException(Status.DATASOURCE_EXIST,
                () -> dataSourceService.updateDataSource(loginUser, postgreSqlDatasourceParam));

        try (
                MockedStatic<DataSourceClientProvider> mockedStaticDataSourceClientProvider =
                        Mockito.mockStatic(DataSourceClientProvider.class)) {
            // DATASOURCE_CONNECT_FAILED
            when(dataSourceDao.queryDataSourceByName(postgreSqlDatasourceParam.getName())).thenReturn(null);

            // DESCRIPTION TOO LONG
            postgreSqlDatasourceParam.setNote(randomStringWithLengthN(512));
            assertThrowsServiceException(Status.DESCRIPTION_TOO_LONG_ERROR,
                    () -> dataSourceService.updateDataSource(loginUser, postgreSqlDatasourceParam));
            postgreSqlDatasourceParam.setNote(dataSourceDesc);

            // SUCCESS
            assertDoesNotThrow(() -> dataSourceService.updateDataSource(loginUser, postgreSqlDatasourceParam));

            // Duplicated Key Exception
            when(dataSourceDao.updateById(Mockito.any(DataSource.class))).thenThrow(DuplicateKeyException.class);
            assertThrowsServiceException(Status.DATASOURCE_EXIST,
                    () -> dataSourceService.updateDataSource(loginUser, postgreSqlDatasourceParam));
        }
    }

    @Test
    public void testProjectPagingFiltersTypeInDatabase() {
        User user = getAdminUser();
        Page<DataSource> databasePage = new Page<>(2, 10);
        databasePage.setTotal(24);
        databasePage.setRecords(Collections.emptyList());
        when(dataSourceDao.queryByProjectCode(Mockito.any(), Mockito.eq(PROJECT_CODE),
                Mockito.eq("orders"), Mockito.eq(DbType.MYSQL.getCode()))).thenReturn(databasePage);

        PageInfo<DataSource> result = dataSourceService.queryDataSourceListPaging(
                user, PROJECT_CODE, "orders", 2, 10, DbType.MYSQL.getCode());

        Assertions.assertEquals(24, result.getTotal());
        Assertions.assertEquals(2, result.getCurrentPage());
        Assertions.assertEquals(10, result.getPageNo());
        Assertions.assertEquals(3, result.getTotalPage());
        Mockito.verify(projectService).checkProjectAndAuthThrowException(user, PROJECT_CODE, null);
    }

    @Test
    public void testQueryDataSourceListPaging() {

        User adminUser = getAdminUser();
        User generalUser = getGeneralUser();
        String searchVal = "";
        int pageNo = 1;
        int pageSize = 10;

        PageInfo<DataSource> pageInfo =
                dataSourceService.queryDataSourceListPaging(adminUser, searchVal, pageNo, pageSize);
        Assertions.assertNotNull(pageInfo);

        // test query datasource as general user with no datasource authed
        when(dataSourceList.getRecords()).thenReturn(getSingleDataSourceList());
        when(dataSourceDao.queryDataSourcePagingByIds(Mockito.any(), Mockito.any(), Mockito.any()))
                .thenReturn(dataSourceList);
        assertDoesNotThrow(() -> dataSourceService.queryDataSourceListPaging(generalUser, searchVal, pageNo, pageSize));

        // test query datasource as general user with datasource authed
        when(resourcePermissionCheckService.userOwnedResourceIdsAcquisition(AuthorizationType.DATASOURCE,
                generalUser.getId(), dataSourceServiceLogger)).thenReturn(Collections.singleton(1));

        assertDoesNotThrow(() -> dataSourceService.queryDataSourceListPaging(generalUser, searchVal, pageNo, pageSize));
    }

    @Test
    public void testConnectionTest() {
        User loginUser = getAdminUser();
        int dataSourceId = -1;
        when(dataSourceDao.queryById(dataSourceId)).thenReturn(null);
        assertThrowsServiceException(Status.RESOURCE_NOT_EXIST,
                () -> dataSourceService.connectionTest(loginUser, dataSourceId));

        try (
                MockedStatic<DataSourceUtils> ignored =
                        Mockito.mockStatic(DataSourceUtils.class)) {
            DataSource dataSource = getOracleDataSource(999);
            when(dataSourceDao.queryById(dataSource.getId())).thenReturn(dataSource);
            DataSourceProcessor dataSourceProcessor = Mockito.mock(DataSourceProcessor.class);

            when(DataSourceUtils.getDatasourceProcessor(Mockito.any())).thenReturn(dataSourceProcessor);
            when(dataSourceProcessor.checkDataSourceConnectivity(Mockito.any())).thenReturn(true);
            passResourcePermissionCheckService();
            assertDoesNotThrow(() -> dataSourceService.connectionTest(loginUser, dataSource.getId()));

            when(dataSourceProcessor.checkDataSourceConnectivity(Mockito.any())).thenReturn(false);
            assertThrowsServiceException(Status.CONNECTION_TEST_FAILURE,
                    () -> dataSourceService.connectionTest(loginUser, dataSource.getId()));
        }

    }

    @Test
    public void testDelete() {
        User loginUser = getAdminUser();
        int dataSourceId = 1;
        // resource not exist
        when(dataSourceDao.queryById(dataSourceId)).thenReturn(null);
        assertThrowsServiceException(Status.RESOURCE_NOT_EXIST,
                () -> dataSourceService.delete(loginUser, dataSourceId));

        // user no operation perm
        DataSource dataSource = new DataSource();
        dataSource.setUserId(0);
        when(dataSourceDao.queryById(dataSourceId)).thenReturn(dataSource);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> dataSourceService.delete(loginUser, dataSourceId));

        // success
        dataSource.setUserId(-1);
        loginUser.setUserType(UserType.ADMIN_USER);
        loginUser.setId(1);
        dataSource.setId(22);
        passResourcePermissionCheckService();
        when(dataSourceDao.queryById(dataSourceId)).thenReturn(dataSource);
        assertDoesNotThrow(() -> dataSourceService.delete(loginUser, dataSourceId));
        Mockito.verify(datasourceUserDao).deleteByDatasourceId(dataSourceId);

    }

    @Test
    public void testUnAuthDatasource() {
        int userId = 3;

        User generalUser = getGeneralUser();
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> dataSourceService.unAuthDatasource(generalUser, userId));
        Mockito.verifyNoInteractions(dataSourceDao);

        User adminUser = getAdminUser();
        when(dataSourceDao.queryAuthedDatasource(userId)).thenReturn(getSingleDataSourceList());
        when(dataSourceDao.queryDatasourceExceptUserId(userId)).thenReturn(getDataSourceList());
        List<DataSourceSimpleInfoVO> dataSources = dataSourceService.unAuthDatasource(adminUser, userId);

        Assertions.assertEquals(2, dataSources.size());
        Assertions.assertTrue(dataSources.stream().noneMatch(dataSource -> dataSource.getId() == 3));
        dataSources.forEach(this::assertDataSourceSimpleInfo);
    }

    @Test
    public void testAuthedDatasource() {
        int userId = 3;

        User generalUser = getGeneralUser();
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> dataSourceService.authedDatasource(generalUser, userId));
        Mockito.verifyNoInteractions(dataSourceDao);

        User adminUser = getAdminUser();
        when(dataSourceDao.queryAuthedDatasource(userId)).thenReturn(getSingleDataSourceList());
        List<DataSourceSimpleInfoVO> dataSources = dataSourceService.authedDatasource(adminUser, userId);

        Assertions.assertEquals(1, dataSources.size());
        Assertions.assertEquals(3, dataSources.get(0).getId());
        assertDataSourceSimpleInfo(dataSources.get(0));
    }

    @Test
    public void testQueryDataSourceList() {
        User adminUser = getAdminUser();
        assertDoesNotThrow(() -> dataSourceService.queryDataSourceList(adminUser, DbType.MYSQL.ordinal()));

        User generalUser = getGeneralUser();

        when(resourcePermissionCheckService.userOwnedResourceIdsAcquisition(AuthorizationType.DATASOURCE,
                generalUser.getId(), dataSourceServiceLogger)).thenReturn(Collections.emptySet());
        List<DataSource> emptyList = dataSourceService.queryDataSourceList(generalUser, DbType.MYSQL.ordinal());
        Assertions.assertEquals(emptyList.size(), 0);

        when(resourcePermissionCheckService.userOwnedResourceIdsAcquisition(AuthorizationType.DATASOURCE,
                generalUser.getId(), dataSourceServiceLogger)).thenReturn(Collections.singleton(1));

        DataSource dataSource = new DataSource();
        dataSource.setId(1);
        dataSource.setType(DbType.MYSQL);
        dataSource.setConnectionParams("{\"password\":\"top-secret\",\"user\":\"example\"}");
        when(dataSourceDao.queryByIds(Collections.singleton(1)))
                .thenReturn(Collections.singletonList(dataSource));

        List<DataSource> list =
                dataSourceService.queryDataSourceList(generalUser, DbType.MYSQL.ordinal());
        Assertions.assertEquals(1, list.size());
        Assertions.assertEquals(Constants.XXXXXX,
                JSONUtils.parseObject(list.get(0).getConnectionParams()).path(Constants.PASSWORD).asText());
        Assertions.assertFalse(list.get(0).getConnectionParams().contains("top-secret"));
        Assertions.assertEquals("example",
                JSONUtils.parseObject(list.get(0).getConnectionParams()).path("user").asText());
    }

    @Test
    public void testQueryDataSourceListMasksMissingAndMalformedConnectionParams() {
        DataSource missing = new DataSource();
        missing.setId(10);
        missing.setType(DbType.MYSQL);

        DataSource malformed = new DataSource();
        malformed.setId(11);
        malformed.setType(DbType.MYSQL);
        malformed.setConnectionParams("{invalid-secret-data");

        List<DataSource> dataSources = new ArrayList<>();
        dataSources.add(missing);
        dataSources.add(malformed);
        when(dataSourceDao.queryDataSourceByType(0, DbType.MYSQL.ordinal())).thenReturn(dataSources);

        List<DataSource> result = dataSourceService.queryDataSourceList(getAdminUser(), DbType.MYSQL.ordinal());

        Assertions.assertEquals(2, result.size());
        for (DataSource dataSource : result) {
            Assertions.assertEquals(Constants.XXXXXX,
                    JSONUtils.parseObject(dataSource.getConnectionParams()).path(Constants.PASSWORD).asText());
        }
        Assertions.assertFalse(result.get(1).getConnectionParams().contains("invalid-secret-data"));
    }

    @Test
    public void testQueryDataSourceListMasksSshPrivateKey() {
        DataSource ssh = new DataSource();
        ssh.setId(12);
        ssh.setType(DbType.SSH);
        ssh.setConnectionParams("{\"password\":\"secret-password\",\"privateKey\":\"secret-key\"}");
        when(dataSourceDao.queryDataSourceByType(0, DbType.SSH.ordinal()))
                .thenReturn(Collections.singletonList(ssh));

        List<DataSource> result = dataSourceService.queryDataSourceList(getAdminUser(), DbType.SSH.ordinal());

        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals(Constants.XXXXXX,
                JSONUtils.parseObject(result.get(0).getConnectionParams()).path(Constants.PASSWORD).asText());
        Assertions.assertEquals(Constants.XXXXXX,
                JSONUtils.parseObject(result.get(0).getConnectionParams()).path("privateKey").asText());
        Assertions.assertFalse(result.get(0).getConnectionParams().contains("secret-key"));
    }

    @Test
    public void verifyDataSourceNameTest() {
        User loginUser = new User();
        loginUser.setUserType(UserType.GENERAL_USER);
        String dataSourceName = "dataSource1";
        when(dataSourceDao.queryDataSourceByName(dataSourceName)).thenReturn(getDataSourceList());
        assertThrowsServiceException(Status.DATASOURCE_EXIST,
                () -> dataSourceService.verifyDataSourceName(dataSourceName));
    }

    @Test
    public void testQueryDataSource() {
        // datasource not exists
        when(dataSourceDao.queryById(999)).thenReturn(null);
        User loginUser = new User();
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setId(2);

        assertThrowsServiceException(Status.RESOURCE_NOT_EXIST,
                () -> dataSourceService.queryDataSource(999, loginUser));

        DataSource dataSource = getOracleDataSource(1);
        when(dataSourceDao.queryById(dataSource.getId())).thenReturn(dataSource);
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.DATASOURCE,
                loginUser.getId(), DATASOURCE, baseServiceLogger)).thenReturn(true);

        // no perm
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.DATASOURCE,
                new Object[]{dataSource.getId()}, loginUser.getId(), baseServiceLogger)).thenReturn(false);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> dataSourceService.queryDataSource(dataSource.getId(), loginUser));

        // success
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.DATASOURCE,
                new Object[]{dataSource.getId()}, loginUser.getId(), baseServiceLogger)).thenReturn(true);
        BaseDataSourceParamDTO paramDTO = dataSourceService.queryDataSource(dataSource.getId(), loginUser);
        Assertions.assertNotNull(paramDTO);
        Assertions.assertTrue(paramDTO.isPasswordConfigured());
        Assertions.assertEquals(Constants.XXXXXX, paramDTO.getPassword());

        dataSource.setConnectionParams(dataSource.getConnectionParams().replace("\"password\":\"oracle\"", "\"password\":\"\""));
        BaseDataSourceParamDTO emptyPasswordParamDTO = dataSourceService.queryDataSource(dataSource.getId(), loginUser);
        Assertions.assertFalse(emptyPasswordParamDTO.isPasswordConfigured());
        Assertions.assertEquals(Constants.XXXXXX, emptyPasswordParamDTO.getPassword());
    }

    private List<DataSource> getDataSourceList() {

        List<DataSource> dataSources = new ArrayList<>();
        dataSources.add(getOracleDataSource(1));
        dataSources.add(getOracleDataSource(2));
        dataSources.add(getOracleDataSource(3));
        return dataSources;
    }

    private List<DataSource> getSingleDataSourceList() {
        return Collections.singletonList(getOracleDataSource(3));
    }

    private void assertDataSourceSimpleInfo(DataSourceSimpleInfoVO dataSource) {
        Assertions.assertNotNull(dataSource.getId());
        Assertions.assertEquals("test", dataSource.getName());
        Assertions.assertEquals(2, JSONUtils.parseObject(JSONUtils.toJsonString(dataSource)).size());
    }

    private DataSource getOracleDataSource() {
        DataSource dataSource = new DataSource();
        dataSource.setName("test");
        dataSource.setNote("Note");
        dataSource.setType(DbType.ORACLE);
        dataSource.setConnectionParams(
                "{\"connectType\":\"ORACLE_SID\",\"address\":\"jdbc:oracle:thin:@192.168.xx.xx:49161\",\"database\":\"XE\","
                        + "\"jdbcUrl\":\"jdbc:oracle:thin:@192.168.xx.xx:49161/XE\",\"user\":\"system\",\"password\":\"oracle\"}");

        return dataSource;
    }

    private DataSource getOracleDataSource(int dataSourceId) {
        DataSource dataSource = new DataSource();
        dataSource.setId(dataSourceId);
        dataSource.setName("test");
        dataSource.setNote("Note");
        dataSource.setType(DbType.ORACLE);
        dataSource.setConnectionParams(
                "{\"connectType\":\"ORACLE_SID\",\"address\":\"jdbc:oracle:thin:@192.168.xx.xx:49161\",\"database\":\"XE\","
                        + "\"jdbcUrl\":\"jdbc:oracle:thin:@192.168.xx.xx:49161/XE\",\"user\":\"system\",\"password\":\"oracle\"}");

        return dataSource;
    }

    @Test
    public void buildParameter() {
        OracleDataSourceParamDTO oracleDatasourceParamDTO = new OracleDataSourceParamDTO();
        oracleDatasourceParamDTO.setHost("192.168.9.1");
        oracleDatasourceParamDTO.setPort(1521);
        oracleDatasourceParamDTO.setDatabase("im");
        oracleDatasourceParamDTO.setUserName("test");
        oracleDatasourceParamDTO.setPassword("test");
        oracleDatasourceParamDTO.setConnectType(DbConnectType.ORACLE_SERVICE_NAME);

        ConnectionParam connectionParam = DataSourceUtils.buildConnectionParams(oracleDatasourceParamDTO);
        String expected =
                "{\"user\":\"test\",\"password\":\"test\",\"address\":\"jdbc:oracle:thin:@//192.168.9.1:1521\",\"database\":\"im\",\"jdbcUrl\":\"jdbc:oracle:thin:@//192.168.9.1:1521/im\","
                        + "\"driverClassName\":\"oracle.jdbc.OracleDriver\",\"validationQuery\":\"select 1 from dual\",\"connectType\":\"ORACLE_SERVICE_NAME\"}";
        Assertions.assertEquals(expected, JSONUtils.toJsonString(connectionParam));

    }

    @Test
    public void buildParameterWithDecodePassword() {
        try (MockedStatic<PropertyUtils> mockedStaticPropertyUtils = Mockito.mockStatic(PropertyUtils.class)) {
            mockedStaticPropertyUtils
                    .when(() -> PropertyUtils.getBoolean(DataSourceConstants.DATASOURCE_ENCRYPTION_ENABLE, false))
                    .thenReturn(true);
            Map<String, String> other = new HashMap<>();
            other.put("autoDeserialize", "yes");
            other.put("allowUrlInLocalInfile", "true");
            other.put("useSSL", "true");
            MySQLDataSourceParamDTO mysqlDatasourceParamDTO = new MySQLDataSourceParamDTO();
            mysqlDatasourceParamDTO.setHost("192.168.9.1");
            mysqlDatasourceParamDTO.setPort(1521);
            mysqlDatasourceParamDTO.setDatabase("im");
            mysqlDatasourceParamDTO.setUserName("test");
            mysqlDatasourceParamDTO.setPassword("123456");
            mysqlDatasourceParamDTO.setOther(other);
            ConnectionParam connectionParam = DataSourceUtils.buildConnectionParams(mysqlDatasourceParamDTO);
            String expected =
                    "{\"user\":\"test\",\"password\":\"bnVsbE1USXpORFUy\",\"address\":\"jdbc:mysql://192.168.9.1:1521\","
                            +
                            "\"database\":\"im\",\"jdbcUrl\":\"jdbc:mysql://192.168.9.1:1521/im\",\"driverClassName\":\"com.mysql.cj.jdbc.Driver\","
                            +
                            "\"validationQuery\":\"select 1\",\"other\":{\"autoDeserialize\":\"yes\",\"allowUrlInLocalInfile\":\"true\",\"useSSL\":\"true\"}}";
            Assertions.assertEquals(expected, JSONUtils.toJsonString(connectionParam));
        }

        MySQLDataSourceParamDTO mysqlDatasourceParamDTO = new MySQLDataSourceParamDTO();
        mysqlDatasourceParamDTO.setHost("192.168.9.1");
        mysqlDatasourceParamDTO.setPort(1521);
        mysqlDatasourceParamDTO.setDatabase("im");
        mysqlDatasourceParamDTO.setUserName("test");
        mysqlDatasourceParamDTO.setPassword("123456");
        ConnectionParam connectionParam = DataSourceUtils.buildConnectionParams(mysqlDatasourceParamDTO);
        String expected =
                "{\"user\":\"test\",\"password\":\"123456\",\"address\":\"jdbc:mysql://192.168.9.1:1521\",\"database\":\"im\","
                        + "\"jdbcUrl\":\"jdbc:mysql://192.168.9.1:1521/im\",\"driverClassName\":\"com.mysql.cj.jdbc.Driver\",\"validationQuery\":\"select 1\"}";
        Assertions.assertEquals(expected, JSONUtils.toJsonString(connectionParam));
    }

    /**
     * get Mock Admin User
     *
     * @return admin user
     */
    private User getAdminUser() {
        User loginUser = new User();
        loginUser.setId(1);
        loginUser.setUserName("admin");
        loginUser.setUserType(UserType.ADMIN_USER);
        return loginUser;
    }

    private User getGeneralUser() {
        User loginUser = new User();
        loginUser.setId(2);
        loginUser.setUserName("user");
        loginUser.setUserType(UserType.GENERAL_USER);
        return loginUser;
    }

    /**
     * test check connection
     */
    @Test
    public void testCheckConnection() throws Exception {
        DbType dataSourceType = DbType.POSTGRESQL;
        String dataSourceName = "dataSource01";
        String dataSourceDesc = "test dataSource";

        PostgreSQLDataSourceParamDTO postgreSqlDatasourceParam = new PostgreSQLDataSourceParamDTO();
        postgreSqlDatasourceParam.setDatabase(dataSourceName);
        postgreSqlDatasourceParam.setNote(dataSourceDesc);
        postgreSqlDatasourceParam.setHost("172.16.133.200");
        postgreSqlDatasourceParam.setPort(5432);
        postgreSqlDatasourceParam.setDatabase("yak-ops");
        postgreSqlDatasourceParam.setUserName("postgres");
        postgreSqlDatasourceParam.setPassword("");
        ConnectionParam connectionParam = DataSourceUtils.buildConnectionParams(postgreSqlDatasourceParam);

        try (
                MockedStatic<DataSourceUtils> mockedStaticDataSourceClientProvider =
                        Mockito.mockStatic(DataSourceUtils.class)) {
            DataSourceProcessor dataSourceProcessor = Mockito.mock(DataSourceProcessor.class);

            when(DataSourceUtils.getDatasourceProcessor(Mockito.any())).thenReturn(dataSourceProcessor);
            when(dataSourceProcessor.checkDataSourceConnectivity(Mockito.any())).thenReturn(false);

            assertThrowsServiceException(Status.CONNECTION_TEST_FAILURE,
                    () -> dataSourceService.checkConnection(dataSourceType, connectionParam));

            when(dataSourceProcessor.checkDataSourceConnectivity(Mockito.any())).thenReturn(true);
            assertDoesNotThrow(() -> dataSourceService.checkConnection(dataSourceType, connectionParam));
        }
    }

    @Test
    public void testGetDatabases() throws SQLException {
        User loginUser = getAdminUser();

        DataSource dataSource = getOracleDataSource();
        int datasourceId = 1;
        dataSource.setId(datasourceId);
        when(dataSourceDao.queryById(datasourceId)).thenReturn(null);

        try {
            dataSourceService.getDatabases(loginUser, datasourceId);
        } catch (Exception e) {
            Assertions.assertTrue(e.getMessage().contains(Status.QUERY_DATASOURCE_ERROR.getMsg()));
        }

        when(dataSourceDao.queryById(datasourceId)).thenReturn(dataSource);
        MySQLConnectionParam connectionParam = new MySQLConnectionParam();
        Connection connection = Mockito.mock(Connection.class);
        MockedStatic<DataSourceUtils> dataSourceUtils = Mockito.mockStatic(DataSourceUtils.class);
        dataSourceUtils.when(() -> DataSourceUtils.getConnection(Mockito.any(), Mockito.any())).thenReturn(connection);
        dataSourceUtils.when(() -> DataSourceUtils.buildConnectionParams(Mockito.any(), Mockito.any()))
                .thenReturn(connectionParam);
        passResourcePermissionCheckService();

        try {
            dataSourceService.getDatabases(loginUser, datasourceId);
        } catch (Exception e) {
            Assertions.assertTrue(e.getMessage().contains(Status.GET_DATASOURCE_TABLES_ERROR.getMsg()));
        }

        dataSourceUtils.when(() -> DataSourceUtils.buildConnectionParams(Mockito.any(), Mockito.any()))
                .thenReturn(null);

        try {
            dataSourceService.getDatabases(loginUser, datasourceId);
        } catch (Exception e) {
            Assertions.assertTrue(e.getMessage().contains(Status.DATASOURCE_CONNECT_FAILED.getMsg()));
        }
        connection.close();
        dataSourceUtils.close();
    }
}
