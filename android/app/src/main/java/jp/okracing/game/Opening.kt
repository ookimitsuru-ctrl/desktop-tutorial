package jp.okracing.game

import jp.okracing.core.Session

/** 起動したときに流す映像。ない場合は、すぐにタイトルの選択画面を出す */
interface Opening {
    /** 描く車とコース */
    val session: Session
    fun step(dt: Double)
    fun draw(ctx: Ctx2D)
    val done: Boolean
    /** 確認用の数値 */
    val info: String
}
