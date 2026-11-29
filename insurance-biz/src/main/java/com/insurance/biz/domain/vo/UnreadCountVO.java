package com.insurance.biz.domain.vo;

/** 未读站内信数量。单独包一层，方便以后加"按类型未读"之类的字段。 */
public record UnreadCountVO(long count) {
}
