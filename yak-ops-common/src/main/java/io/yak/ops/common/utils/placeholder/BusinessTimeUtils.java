package io.yak.ops.common.utils.placeholder;

import static io.yak.ops.common.constants.DateConstants.PARAMETER_FORMAT_DATE;
import static io.yak.ops.common.constants.DateConstants.PARAMETER_FORMAT_TIME;

import io.yak.ops.common.constants.DateConstants;
import io.yak.ops.common.enums.CommandType;
import io.yak.ops.common.utils.DateUtils;

import org.apache.commons.lang3.StringUtils;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

public class BusinessTimeUtils {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern(PARAMETER_FORMAT_DATE);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern(PARAMETER_FORMAT_TIME);

    private BusinessTimeUtils() {
        throw new IllegalStateException("BusinessTimeUtils class");
    }

    /**
     * get business time in parameters by different command types
     *
     * @param commandType command type
     * @param runTime     run time or schedule time
     * @return business time
     */
    public static Map<String, String> getBusinessTime(CommandType commandType, Date runTime, String timezone) {
        Map<String, String> result = new HashMap<>();
        if (commandType == CommandType.COMPLEMENT_DATA && runTime == null) {
            return result;
        }
        // Yak Ops uses the command calendar for both the run date and its previous day.
        ZoneId zone = ZoneId.of(StringUtils.defaultIfBlank(timezone, DateUtils.getTimezone()));
        Instant instant = runTime == null ? Instant.now() : Instant.ofEpochMilli(runTime.getTime());
        ZonedDateTime current = instant.atZone(zone);
        result.put(DateConstants.PARAMETER_CURRENT_DATE, DAY.format(current));
        result.put(DateConstants.PARAMETER_BUSINESS_DATE, DAY.format(current.toLocalDate().minusDays(1)));
        result.put(DateConstants.PARAMETER_DATETIME, TIME.format(current));
        return result;
    }
}
