package io.github.tsuyoshioiwa.pdk.application;

/**
 * 診断の発生工程 (ADR-0023 決定1)。{@link BuildDiagnostic#phase()} に入る。
 *
 * <p><b>宣言順が SVG 生成の工程順</b> (ADR-0022 決定2) であり、表示順の第 2 項目になる (ADR-0023 決定4)。
 * {@link Diagnostics#DISPLAY_ORDER} は宣言順 (ordinal) で比較するため、定数を並べ替えたり間に別の値を挟んだりしない。
 * 工程を追加するときは工程順の位置に置く。
 *
 * <p>同じパッケージが 2 つの工程を担うことがあり、工程とパッケージは 1 対 1 ではない (layout は LAYOUT と
 * EDGE_LABEL_LAYOUT、validation は FIXED_VALIDATION と GEOMETRY_VALIDATION)。発生元のコードは工程から識別できる。
 *
 * <p>各工程の診断と変換元の対応は {@link Diagnostics} を参照。現在、診断の変換があるのは LAYOUT、FIXED_VALIDATION、
 * ROUTING の 3 つである。
 */
public enum Phase {
    /** registry。型と具象要素を読み込む。この工程の診断の変換はまだない。 */
    REGISTRY,
    /** diagram。図の原本を読み、参照と属性を解決する。この工程の診断の変換はまだない。 */
    DIAGRAM,
    /** layout (図形配置)。図形・コンテナ・図形ラベル、接続点、指定点列の絶対座標を確定する。変換元は layout の {@code LayoutDiagnostic}。 */
    LAYOUT,
    /** validation。FIXED の指定経路を配線の前に検査する。変換元は validation の {@code Diagnostic}。 */
    FIXED_VALIDATION,
    /** routing。AUTO・VIA を配線する (辺単位の失敗、グラフ全体の失敗、VIA の警告)。変換元は routing の {@code RoutingResult}。 */
    ROUTING,
    /** layout (辺ラベル配置)。確定した経路に辺ラベルを配置する。この工程の診断の変換は後続で追加する。 */
    EDGE_LABEL_LAYOUT,
    /** scene。描画要素と描画順を確定する。この工程の診断の変換はまだない。 */
    SCENE,
    /** validation。Scene 上でラベルの重なりや配線との交差を検査する。この工程の診断の変換はまだない。 */
    GEOMETRY_VALIDATION,
    /** render。検査済みの Scene から SVG を生成する。この工程の診断の変換はまだない。 */
    RENDER,
    /** application。生成した SVG を出力先に保存する。この工程の診断の変換はまだない。 */
    OUTPUT
}
