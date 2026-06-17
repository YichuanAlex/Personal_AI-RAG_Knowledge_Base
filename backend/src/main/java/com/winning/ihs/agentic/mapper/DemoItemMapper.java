package com.winning.ihs.agentic.mapper;

import com.winning.ihs.agentic.model.DemoItem;
import org.apache.ibatis.annotations.*;

import java.util.List;

/**
 * DemoItem MyBatis Mapper — SQLite 数据访问。
 */
@Mapper
public interface DemoItemMapper {

    @Select("SELECT * FROM demo_item")
    List<DemoItem> findAll();

    @Select("SELECT * FROM demo_item WHERE id = #{id}")
    DemoItem findById(Long id);

    @Insert("INSERT INTO demo_item(name, description, created_at) VALUES(#{name}, #{description}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(DemoItem item);

    @Update("UPDATE demo_item SET name=#{name}, description=#{description} WHERE id=#{id}")
    int update(DemoItem item);

    @Delete("DELETE FROM demo_item WHERE id = #{id}")
    int deleteById(Long id);
}
