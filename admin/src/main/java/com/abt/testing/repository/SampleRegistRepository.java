package com.abt.testing.repository;

import com.abt.testing.entity.SampleRegist;
import jakarta.persistence.Tuple;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

public interface SampleRegistRepository extends JpaRepository<SampleRegist, String> {
    int SAMPLE_NO_BATCH_SIZE = 1000;

    /**
     * 查询去重的委托项目下的检测项目
     * @param entrustIds 委托编号集合
     */
    @Query(value = """
            select distinct entrustId, CheckModeuleId, CheckModeuleName
            from T_SampleRegist_CheckModeuleItem 
            where entrustId in (:entrustIds)
            """, nativeQuery = true)
    Set<Tuple> findDistinctCheckModulesByEntrustId(Set<String> entrustIds);


    List<SampleRegist> findByNewSampleNoIn(Collection<String> newSampleNos);

    /**
     * 分批查询样品登记，控制 SQL Server 单条语句的参数数量。
     */
    default List<SampleRegist> findByNewSampleNoInBatches(Collection<String> newSampleNos) {
        List<String> sampleNos = List.copyOf(newSampleNos);
        List<SampleRegist> samples = new ArrayList<>();
        for (int start = 0; start < sampleNos.size(); start += SAMPLE_NO_BATCH_SIZE) {
            int end = Math.min(start + SAMPLE_NO_BATCH_SIZE, sampleNos.size());
            samples.addAll(findByNewSampleNoIn(sampleNos.subList(start, end)));
        }
        return samples;
    }
}
