package io.yak.ops.datasource2.core.connector;

/** 校验当前调用者的项目权限，返回用于审计的用户名称。 */
@FunctionalInterface
public interface ProjectAccess {

    String authorize(long projectCode, boolean write);
}
