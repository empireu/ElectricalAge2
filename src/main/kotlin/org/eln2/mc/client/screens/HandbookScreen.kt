package org.eln2.mc.client.screens

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.BookViewScreen
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.MutableComponent
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.common.content.HandbookChapter

@ClientOnly
object HandbookScreen {
    private const val CONTENTS_PAGE_COUNT = 1
    private const val COVER_PAGE_COUNT = 1

    private class Pages(val pages: List<Component>) : BookViewScreen.BookAccess {
        override fun getPageCount() = pages.size

        override fun getPageRaw(pIndex: Int): FormattedText = pages[pIndex]
    }

    fun open() {
        Minecraft.getInstance().setScreen(BookViewScreen(Pages(createPages())))
    }

    fun createPages(): List<Component> {
        val pages = ArrayList<Component>()

        pages.add(
            heading(Component.translatable("handbook.$MODID.title"))
                .append(Component.translatable("handbook.$MODID.introduction"))
        )

        pages.add(createContents())

        HandbookChapter.entries.forEach { chapter ->
            for (number in 1..chapter.pageCount) {
                val text = Component.translatable("handbook.$MODID.${chapter.id}.$number")

                pages.add(
                    if (number == 1) {
                        heading(titleOf(chapter)).append(text)
                    }
                    else {
                        text
                    }
                )
            }
        }

        return pages
    }

    private fun createContents(): Component {
        val contents = heading(Component.translatable("handbook.$MODID.contents"))
        var pageNumber = COVER_PAGE_COUNT + CONTENTS_PAGE_COUNT + 1

        HandbookChapter.entries.forEachIndexed { index, chapter ->
            val target = pageNumber.toString()

            if (index > 0) {
                contents.append("\n")
            }

            contents.append(
                titleOf(chapter).withStyle {
                    it.withColor(ChatFormatting.DARK_BLUE)
                        .withClickEvent(ClickEvent(ClickEvent.Action.CHANGE_PAGE, target))
                }
            )

            pageNumber += chapter.pageCount
        }

        return contents
    }

    private fun titleOf(chapter: HandbookChapter) = Component.translatable("handbook.$MODID.${chapter.id}.title")

    private fun heading(title: MutableComponent): MutableComponent = Component.empty()
        .append(title.withStyle(ChatFormatting.BOLD, ChatFormatting.DARK_RED))
        .append("\n\n")
}
