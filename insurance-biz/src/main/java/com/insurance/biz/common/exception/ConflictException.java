package com.insurance.biz.common.exception;

/** 当前状态与请求冲突，对应 HTTP 409。 */
public class ConflictException extends CommonException {

    public ConflictException(String message) {
        super(message, 409);
    }
}