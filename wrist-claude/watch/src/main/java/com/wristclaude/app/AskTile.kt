package com.wristclaude.app

import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders.*
import androidx.wear.protolayout.ModifiersBuilders.*
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture

/** Swipe over from the watch face, tap the big circle, talk. */
class AskTile : TileService() {
    override fun onTileRequest(r: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val look = Look(this)
        val open = Clickable.Builder().setId("ask").setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(
            ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(AskActivity::class.java.name).build()).build()).build()
        val circle = Box.Builder().setWidth(dp(112f)).setHeight(dp(112f))
            .setModifiers(Modifiers.Builder().setClickable(open)
                .setSemantics(Semantics.Builder().setContentDescription("Ask Claude").build())
                .setBackground(Background.Builder().setColor(argb(look.accent)).setCorner(Corner.Builder().setRadius(dp(56f)).build()).build()).build())
            .addContent(Text.Builder().setText("Ask").setFontStyle(FontStyle.Builder().setSize(sp(26f)).setColor(argb(Look.ink(look.accent))).build()).build())
            .build()
        val root = Box.Builder().setWidth(expand()).setHeight(expand())
            .setModifiers(Modifiers.Builder().setClickable(open).build()).addContent(circle).build()
        return now(TileBuilders.Tile.Builder().setResourcesVersion("1").setTileTimeline(Timeline.fromLayoutElement(root)).build())
    }

    override fun onTileResourcesRequest(r: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        now(ResourceBuilders.Resources.Builder().setVersion("1").build())

    private fun <T : Any> now(v: T): ListenableFuture<T> = CallbackToFutureAdapter.getFuture { it.set(v); "now" }
}
