package io.yak.ops.metadata.messaging;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.Namespace;

import java.util.List;

public interface TopicCatalog {

    List<NameIdentifier> listTopics(Namespace namespace);

    Topic loadTopic(NameIdentifier identifier);
}
