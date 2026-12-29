package io.github.tsuyoshioiwa.pdk.validation;

/**
 * エッジのどちらの端か。診断の対象を、メッセージを解析しなくても追跡できるようにする。
 */
public enum EdgeEnd {
    /** 接続元。経路の始点側。 */
    SOURCE,
    /** 接続先。経路の終点側。 */
    TARGET
}
