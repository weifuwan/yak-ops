package io.yak.ops.datasource2.listener;

import io.yak.ops.datasource2.listener.event.DataSourceEvent;

public interface DataSourceEventDispatcher {

    void dispatch(DataSourceEvent event);
}
