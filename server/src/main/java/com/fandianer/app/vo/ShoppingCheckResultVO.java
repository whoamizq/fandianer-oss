package com.fandianer.app.vo;

/**
 * 勾选结果。冲突不抛异常，返回 ok = false + 最新状态，
 * 前端据此刷新那一行并提示「该项已更新」，不打断整个操作。
 */
public record ShoppingCheckResultVO(boolean ok, String msg, ShoppingListVO.Item item) {
}
