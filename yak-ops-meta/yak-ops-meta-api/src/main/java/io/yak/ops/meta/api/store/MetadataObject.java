package io.yak.ops.meta.api.store;

import lombok.Value;

/** 平台对象标识与源端名称分离，revision 只在快照或对象名称发生变化时递增。 */
@Value
public class MetadataObject {

    String id;
    String parentId;
    String kind;
    String name;
    String snapshot;
    long revision;
    boolean stale;
    long modifiedAt;
}
