package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.plugin.task.api.TaskChannel;
import io.yak.ops.plugin.task.api.TaskChannelFactory;
import io.yak.ops.plugin.task.api.TaskConstants;

import com.google.auto.service.AutoService;

@AutoService(TaskChannelFactory.class)
public class DataQualityTaskChannelFactory implements TaskChannelFactory {

    @Override
    public String getName() {
        return TaskConstants.TASK_TYPE_DATA_QUALITY;
    }

    @Override
    public TaskChannel create() {
        return new DataQualityTaskChannel();
    }
}
