package com.tiaoxiu.v4.common;

import java.util.List;

/** 分页结构：前端表格统一吃 total / page / size / rows。 */
public record PageData<T>(long total, int page, int size, List<T> rows) {}
