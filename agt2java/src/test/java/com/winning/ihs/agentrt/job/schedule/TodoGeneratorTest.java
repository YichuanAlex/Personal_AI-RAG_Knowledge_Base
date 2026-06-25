package com.winning.ihs.agentrt.job.schedule;

import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.job.definition.JobDefRecord;
import com.winning.ihs.agentrt.job.definition.JobDefRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TodoGeneratorTest {

    @Mock JobDefRepository defRepository;
    @Mock JobTodoMapper todoMapper;
    CronNextFireCalculator fireCalculator = new CronNextFireCalculator();

    TodoGenerator generator;

    @BeforeEach
    void setUp() {
        generator = new TodoGenerator(defRepository, todoMapper, fireCalculator);
    }

    @Test
    void serialSkipsWhenRunningExists() {
        JobDef def = baseDef();
        def.setBlockStrategy(JobDefRecord.BLOCK_SERIAL);
        def.setNextFireAt(System.currentTimeMillis() - 1000);
        when(defRepository.listDue(anyLong(), anyInt())).thenReturn(List.of(def));
        when(todoMapper.countActiveByJobKey(def.getJobKey())).thenReturn(1);

        int n = generator.generateDueTodos(5000);

        assertThat(n).isZero();
        verify(todoMapper, never()).insert(any());
        verify(defRepository).updateNextFire(eq(def.getJobKey()), anyLong());
    }

    @Test
    void misfireIgnoreAdvancesNextFireOnly() {
        JobDef def = baseDef();
        def.setMisfireStrategy(JobDefRecord.MISFIRE_IGNORE);
        def.setTriggerType("fixed_delay");
        def.setTriggerExpr("fixed_delay:10m");
        long past = System.currentTimeMillis() - 3600_000;
        def.setNextFireAt(past);
        when(defRepository.listDue(anyLong(), anyInt())).thenReturn(List.of(def));
        when(todoMapper.countActiveByJobKey(anyString())).thenReturn(0);

        generator.generateDueTodos(5000);

        verify(todoMapper, times(1)).insert(any());
        verify(defRepository).updateNextFire(eq(def.getJobKey()), longThat(next -> next > System.currentTimeMillis() - 60_000));
    }

    @Test
    void onceJobConsumesScheduleAfterTodoGenerated() {
        JobDef def = baseDef();
        def.setTriggerType("once");
        def.setTriggerExpr("");
        def.setNextFireAt(System.currentTimeMillis() - 1000);
        when(defRepository.listDue(anyLong(), anyInt())).thenReturn(List.of(def));
        when(todoMapper.countActiveByJobKey(anyString())).thenReturn(0);

        generator.generateDueTodos(5000);

        verify(todoMapper, times(1)).insert(any());
        verify(defRepository).updateNextFire(def.getJobKey(), JobNextFireSupport.ONCE_CONSUMED);
    }

    @Test
    void uniqueJobKeyFireAtIgnoresDuplicate() {
        JobDef def = baseDef();
        def.setNextFireAt(System.currentTimeMillis());
        when(defRepository.listDue(anyLong(), anyInt())).thenReturn(List.of(def));
        when(todoMapper.countActiveByJobKey(anyString())).thenReturn(0);
        doThrow(new DataIntegrityViolationException("dup")).when(todoMapper).insert(any());

        int n = generator.generateDueTodos(5000);

        assertThat(n).isZero();
    }

    private static JobDef baseDef() {
        JobDef def = new JobDef();
        def.setJobKey("builtin:global:memory.daily");
        def.setEnabled(1);
        def.setTriggerType("fixed_delay");
        def.setTriggerExpr("fixed_delay:5m");
        def.setMisfireStrategy(JobDefRecord.MISFIRE_IGNORE);
        def.setBlockStrategy(JobDefRecord.BLOCK_SERIAL);
        return def;
    }
}
