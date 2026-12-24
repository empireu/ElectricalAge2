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
    private const val CHAPTERS_PER_CONTENTS_PAGE = 12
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

        pages.addAll(createContents())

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

    private fun createContents(): List<Component> {
        val chapterGroups = HandbookChapter.entries.chunked(CHAPTERS_PER_CONTENTS_PAGE)
        var pageNumber = COVER_PAGE_COUNT + chapterGroups.size + 1

        return chapterGroups.map { chapters ->
            val contents = heading(Component.translatable("handbook.$MODID.contents"))

            chapters.forEachIndexed { index, chapter ->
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

            contents
        }
    }

    private fun titleOf(chapter: HandbookChapter) = Component.translatable("handbook.$MODID.${chapter.id}.title")

    private fun heading(title: MutableComponent): MutableComponent = Component.empty()
        .append(title.withStyle(ChatFormatting.BOLD, ChatFormatting.DARK_RED))
        .append("\n\n")
}
