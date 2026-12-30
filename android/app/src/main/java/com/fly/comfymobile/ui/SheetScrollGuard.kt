package com.fly.comfymobile.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

/**
 * 抽屉内容的「滚动守卫」。
 *
 * Material3 的 ModalBottomSheet 会接管内容滚不动的剩余手势：
 * 列表已经滑到顶、手指继续往回拖，这段位移就落到抽屉身上，抽屉跟着往下走，
 * 一松手就 settle 到 Hidden —— 表现就是「往回翻一下，抽屉自己关了」。
 *
 * 这个连接挂在抽屉内容这一层，比抽屉自己的连接更靠里，先拿到冒泡上来的余量：
 * 剩余位移和剩余速度全部吃掉，抽屉就只认拖顶部横条、点遮罩、返回键这三种关法，
 * 在列表里上下怎么滑都不会误关。
 */
object SheetScrollGuard : NestedScrollConnection {

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource
    ): Offset = if (source == NestedScrollSource.UserInput) {
        // 内容已经滚到头了，剩下的纵向位移由这里吞掉，不再交给抽屉
        Offset(0f, available.y)
    } else {
        Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

/** 给抽屉内容加一层守卫：写法统一成 Modifier.sheetScrollGuard() */
fun Modifier.sheetScrollGuard(): Modifier = this.nestedScroll(SheetScrollGuard)
