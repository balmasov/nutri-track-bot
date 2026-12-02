package com.nutritrack.bot.repository.sql_service.impl.setter;

import com.nutritrack.bot.repository.sql_service.ParamSetter;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.sql.PreparedStatement;
import java.sql.SQLException;

@Component
public class BigIntegerSetter implements ParamSetter {
    @Override
    public boolean handles(Object param) {
        return param instanceof BigInteger;
    }

    @Override
    public void setParam(PreparedStatement stmt, int index, Object param) throws SQLException {
        if (handles(param)) {
            BigInteger bigIntegerValue = (BigInteger) param;
            // Telegram ids fit into BIGINT; binding as BIGINT (not NUMERIC) lets PostgreSQL use indexes.
            stmt.setLong(index, bigIntegerValue.longValueExact());
        } else {
            throw new IllegalArgumentException("Parameter is not a BigInteger: " + param);
        }
    }
}
