package com.insurance.biz.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.insurance.biz.domain.po.ClaimMaterial;
import org.apache.ibatis.annotations.Mapper;

/** 理赔材料 Mapper。 */
@Mapper
public interface ClaimMaterialMapper extends BaseMapper<ClaimMaterial> {
}
