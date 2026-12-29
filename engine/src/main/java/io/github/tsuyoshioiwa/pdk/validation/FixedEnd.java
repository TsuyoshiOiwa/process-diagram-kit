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
 * <p>明示した方向があるときは、それが layout の解決結果 ({@link Endpoint#side()}) と一致しなければならない
 * (角の接続点でも明示された辺を優先する。ADR-0002 決定9)。未指定なら layout が固定経路の最初 (最後) の変位から
 * 決めた辺が {@code endpoint.side()} に入り、検査は方向の矛盾を報告しない。
 *
 * <p>固定点列から期待座標を作ったり、最寄りノードを推定したりしない。期待される接続点はこの型で明示される。
 *
 * @param endpoint          接続点。ノード ID・確定した位置・解決済みの辺
 * @param explicitDirection 利用者が明示した接続方向。未指定なら空
 */
public record FixedEnd(Endpoint endpoint, Optional<Side> explicitDirection) {

    public FixedEnd {
        Objects.requireNonNull(endpoint, "endpoint");
        explicitDirection = Objects.requireNonNull(explicitDirection, "explicitDirection");
        if (explicitDirection.isPresent() && explicitDirection.get() != endpoint.side()) {
            throw new IllegalArgumentException("explicit direction " + explicitDirection.get()
                    + " must match the resolved side " + endpoint.side());
        }
    }

    /** 接続方向を明示した端を作る。明示した方向が解決済みの辺になる。 */
    public static FixedEnd explicit(Endpoint endpoint, Side direction) {
        return new FixedEnd(endpoint, Optional.of(direction));
    }

    /** 接続方向を明示しない端を作る。{@code endpoint.side()} は layout が決めた辺である。 */
    public static FixedEnd unspecified(Endpoint endpoint) {
        return new FixedEnd(endpoint, Optional.empty());
    }

    /** 利用者がこの端の接続方向を明示したか。 */
    public boolean isDirectionExplicit() {
        return explicitDirection.isPresent();
    }
}
