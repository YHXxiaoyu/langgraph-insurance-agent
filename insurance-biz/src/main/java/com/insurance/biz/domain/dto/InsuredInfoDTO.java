package com.insurance.biz.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 被保人信息。
 * <p>
 * 下单时必须提供：保单是给"这个人"买的，出单后要能在保单上看到。
 * 校验放在这里而不是前端，是因为接口可能被别的客户端调用。
 *
 * @param name         被保人姓名
 * @param idNumber     证件号：15 位或 18 位（末位可为 X）
 * @param phone        手机号
 * @param relationship 与投保人关系：self 本人 / spouse 配偶 / child 子女 / parent 父母 / other 其他
 */
public record InsuredInfoDTO(
        @NotBlank(message = "被保人姓名不能为空")
        @Size(min = 2, max = 30, message = "被保人姓名长度 2~30")
        String name,

        @NotBlank(message = "证件号不能为空")
        @Pattern(regexp = "^(\\d{15}|\\d{17}[\\dXx])$", message = "证件号格式不正确")
        String idNumber,

        @NotBlank(message = "手机号不能为空")
        @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
        String phone,

        @NotBlank(message = "与投保人关系不能为空")
        @Pattern(regexp = "self|spouse|child|parent|other",
                message = "关系只能是 self / spouse / child / parent / other")
        String relationship
) {

    /**
     * 落库存 JSON 用。
     * <p>
     * key 用 snake_case，和对外 VO 的命名保持一致；
     * 以后保单 PDF、理赔核对都直接读这份快照。
     */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("id_number", idNumber);
        map.put("phone", phone);
        map.put("relationship", relationship);
        return map;
    }
}
