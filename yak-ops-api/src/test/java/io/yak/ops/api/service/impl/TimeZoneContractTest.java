package io.yak.ops.api.service.impl;

import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.common.constants.DateConstants;
import io.yak.ops.common.enums.CommandType;
import io.yak.ops.common.utils.placeholder.BusinessTimeUtils;

import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TimeZoneContractTest {

    @Test
    void previewUsesQuartzLocalBoundsIncludingStart() {
        SchedulerServiceImpl scheduler = new SchedulerServiceImpl();
        String schedule = "{\"startTime\":\"2098-12-21 09:00:00\",\"endTime\":\"2098-12-21 10:00:00\","
                + "\"timezoneId\":\"Asia/Shanghai\",\"crontab\":\"0 0 9 * * ?\"}";
        Assertions.assertEquals(Collections.singletonList("2098-12-21 09:00:00"),
                scheduler.previewSchedule(null, schedule));
        Assertions.assertThrows(ServiceException.class,
                () -> scheduler.previewSchedule(null, schedule.replace("Asia/Shanghai", "Bad/Zone")));
    }

    @Test
    void businessDayUsesLocalCalendarAcrossDst() {
        Date run = Date.from(Instant.parse("2026-03-09T04:30:00Z"));
        Map<String, String> values = BusinessTimeUtils.getBusinessTime(CommandType.SCHEDULER, run, "America/New_York");
        Assertions.assertEquals("20260309", values.get(DateConstants.PARAMETER_CURRENT_DATE));
        Assertions.assertEquals("20260308", values.get(DateConstants.PARAMETER_BUSINESS_DATE));
        Assertions.assertEquals("20260309003000", values.get(DateConstants.PARAMETER_DATETIME));
        Assertions.assertTrue(BusinessTimeUtils.getBusinessTime(CommandType.COMPLEMENT_DATA, null, "UTC").isEmpty());
    }
}
