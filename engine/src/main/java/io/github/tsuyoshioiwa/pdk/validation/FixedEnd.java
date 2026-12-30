package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;

import java.util.Objects;
import java.util.Optional;

/**
 * 固定経路 (FIXED) の端 1 つの接続情報。{@code routing.FixedRoute} は辺 ID と点列だけなので、接続先や接続方向の
 * 指定の有無は分からない。検査にはこの型で、ノード・確定した接続位置・解決済みの辺・利用者が明示した方向の
 * 有無と値を渡す (ADR-0009)。
 *
 * <p>明示した方向と解決済みの辺 ({@link Endpoint#side()}) は一致しなくてもよい (ADR-0010)。角の接続点は隣接する
 * 2 つの辺のどちらにも属すが、この型を生成する時点では本体矩形が分からず、正当な角の指定と辺上にない指定を
 * 区別できない。方向の不一致だけでは生成を拒否しない。検査時 ({@link FixedRouteValidator}) にノードを解決してから、
 * 解決済みの辺と明示方向の両方で接続点が本体の辺上にあることを確認する。両方なら明示方向を優先し、どちらかで
 * なければ {@code FIXED_END_OFF_EDGE} (ERROR) にする。明示方向で元の配置の不整合を隠さない。
 * 未指定なら layout が決めた辺をそのまま使う。
 *
 * <p>明示方向と経路の整合の検査と、接続ノードの余白からの退出の走査では、同じ方向 ({@link #effectiveSide()}) を
 * 使う。元の {@link Endpoint} は書き換えない。
 *
 * <p>固定点列から期待座標を作ったり、最寄りノードを推定したりしない。期待される接続点はこの型で明示される。
 *
 * @param endpoint          接続点。ノード ID・確定した位置・解決済みの辺
 * @param explicitDirection 利用者が明示した接続方向。未指定なら空 ({@code Optional.empty()})
 */
public record FixedEnd(Endpoint endpoint, Optional<Side> explicitDirection) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code endpoint} または {@code explicitDirection} が null の場合
     */
    public FixedEnd {
        Objects.requireNonNull(endpoint, "endpoint");
        explicitDirection = Objects.requireNonNull(explicitDirection, "explicitDirection");
    }

    /**
     * 接続方向を明示した端を作る。明示した方向は解決済みの辺 ({@code endpoint.side()}) と違ってもよい (角の指定)。
     *
     * @param endpoint  接続点
     * @param direction 利用者が明示した接続方向
     * @return 明示方向を持つ端
     * @throws NullPointerException {@code endpoint} または {@code direction} が null の場合
     */
    public static FixedEnd explicit(Endpoint endpoint, Side direction) {
        return new FixedEnd(endpoint, Optional.of(direction));
    }

    /**
     * 接続方向を明示しない端を作る。{@code endpoint.side()} は layout が決めた辺である。
     *
     * @param endpoint 接続点
     * @return 明示方向のない端
     * @throws NullPointerException {@code endpoint} が null の場合
     */
    public static FixedEnd unspecified(Endpoint endpoint) {
        return new FixedEnd(endpoint, Optional.empty());
    }

    /** 利用者がこの端の接続方向を明示したか。 */
    public boolean isDirectionExplicit() {
        return explicitDirection.isPresent();
    }

    /**
     * 検査に使う接続方向。明示があればそれ、なければ解決済みの辺 ({@link Endpoint#side()})。
     * 明示方向と経路の最初 (最後) の変位との整合の検査と、接続ノードの余白からの退出の走査で同じ値を使う
     * (ADR-0010)。角の接続点で EAST と解決されても NORTH が明示されていれば NORTH で走査する。
     *
     * @return 明示方向。未指定なら {@code endpoint.side()}
     */
    public Side effectiveSide() {
        return explicitDirection.orElse(endpoint.side());
    }
}
