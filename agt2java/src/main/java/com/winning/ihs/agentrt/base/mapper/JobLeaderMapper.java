package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.JobLeader;
import org.apache.ibatis.annotations.*;

@Mapper
public interface JobLeaderMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    @Select("SELECT lock_key AS lockKey, holder_id AS holderId, lease_until AS leaseUntil, updated_at AS updatedAt " +
            "FROM agentrt_job_leader WHERE lock_key = #{lockKey} FOR UPDATE")
    @Results({
            @Result(property = "leaseUntil", column = "leaseUntil", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "updatedAt", column = "updatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    JobLeader selectForUpdate(@Param("lockKey") String lockKey);

    @Update("UPDATE agentrt_job_leader SET holder_id = #{holderId}, lease_until = #{leaseUntil, typeHandler=" + CHAR19 + "}, updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} " +
            "WHERE lock_key = #{lockKey}")
    int updateLease(@Param("lockKey") String lockKey, @Param("holderId") String holderId,
                    @Param("leaseUntil") long leaseUntil, @Param("updatedAt") long updatedAt);

    @Insert("INSERT INTO agentrt_job_leader (lock_key, holder_id, lease_until, updated_at) " +
            "VALUES (#{lockKey}, NULL, #{leaseUntil, typeHandler=" + CHAR19 + "}, #{updatedAt, typeHandler=" + CHAR19 + "}) " +
            "ON CONFLICT (lock_key) DO NOTHING")
    int insertSeed(@Param("lockKey") String lockKey, @Param("leaseUntil") long leaseUntil,
                   @Param("updatedAt") long updatedAt);
}
