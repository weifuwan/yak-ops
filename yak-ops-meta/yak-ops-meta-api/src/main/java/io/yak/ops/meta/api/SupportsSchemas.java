package io.yak.ops.meta.api;

import java.util.List;

/** 按当前连接账号的可见范围读取库。 */
public interface SupportsSchemas {

    List<NameIdentifier> listSchemas(Namespace catalog);

    Schema loadSchema(NameIdentifier schema);
}
