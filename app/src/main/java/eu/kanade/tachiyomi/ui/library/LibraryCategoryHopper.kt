package eu.kanade.tachiyomi.ui.library

import android.R as AR
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.os.Build
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.animation.doOnEnd
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type.ime
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.MaterialMenuSheet
import eu.kanade.tachiyomi.util.system.contextCompatDrawable
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.system.isImeVisible
import eu.kanade.tachiyomi.util.system.rootWindowInsetsCompat
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.hide
import eu.kanade.tachiyomi.util.view.smoothScrollToTop
import eu.kanade.tachiyomi.util.view.text
import kotlin.random.Random
import kotlin.random.nextInt
import uy.kohesive.injekt.api.get
import yokai.i18n.MR
import yokai.util.lang.getString

/**
 * The buttons floating over the library to jump between categories. They slide away with the bottom bar when scrolling
 * and can be swiped to either side.
 */
class LibraryCategoryHopper(private val controller: LibraryController) {
    private val preferences get() = controller.preferences
    private val binding get() = controller.binding

    var isAnimating: Boolean? = null
        private set
    private var animatorSet: AnimatorSet? = null
    val hasMoved = controller.preferences.shownHopperSwipeTutorial().get()
    private var animation: ValueAnimator? = null
    private var offset = 0f
    private val maxOffset: Float
        get() = if (controller.activityBinding?.bottomNav != null && !controller.isSubClass) {
            55f.dpToPx
        } else {
            (
                controller.view?.rootWindowInsetsCompat?.getInsets(systemBars())?.bottom?.toFloat()
                    ?: 0f
                ) + 55f.dpToPx
        }

    var gravity: Int = controller.preferences.hopperGravity().get()
        @SuppressLint("RtlHardcoded")
        set(value) {
            field = value
            binding.jumperCategoryText.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                anchorGravity = when (value) {
                    0 -> Gravity.RIGHT or Gravity.CENTER_VERTICAL
                    2 -> Gravity.LEFT or Gravity.CENTER_VERTICAL
                    else -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                }
                this.gravity = anchorGravity
            }
        }

    /** Follows the library being scrolled by [dy]. */
    fun scrollBy(dy: Int) {
        offset = (offset + dy).coerceIn(0f, maxOffset)
    }

    fun updateAlpha() {
        binding.roundedCategoryHopper.upCategory.alpha = if (controller.isAtTop()) 0.25f else 1f
        binding.roundedCategoryHopper.downCategory.alpha = if (controller.isAtBottom()) 0.25f else 1f
    }

    fun snap() {
        val shortAnimationDuration = controller.resources?.getInteger(
            AR.integer.config_shortAnimTime,
        ) ?: 0
        if (preferences.autohideHopper().get()) {
            val bottomBar = if (controller.isSubClass) null else controller.activityBinding?.bottomNav
            // Flow same snap rules as bottom nav
            val closerToHopperBottom = offset > maxOffset / 2
            val halfWayBottom = bottomBar?.height?.toFloat()?.div(2) ?: 0f
            val closerToBottom = (bottomBar?.translationY ?: 0f) > halfWayBottom
            val atTop = !binding.libraryGridRecycler.recycler.canScrollVertically(-1)
            val closerToEdge =
                if (preferences.hideBottomNavOnScroll().get() && bottomBar != null) {
                    closerToBottom && !atTop
                } else {
                    closerToHopperBottom
                }
            val end = if (closerToEdge) maxOffset else 0f
            animation?.cancel()
            val alphaAnimation = ValueAnimator.ofFloat(offset, end)
            alphaAnimation.addUpdateListener { valueAnimator ->
                offset = valueAnimator.animatedValue as Float
                updateY()
            }
            alphaAnimation.doOnEnd {
                offset = end
                updateY()
            }
            alphaAnimation.duration = shortAnimationDuration.toLong()
            animation = alphaAnimation
            alphaAnimation.start()
        }
    }

    @SuppressLint("RtlHardcoded", "ClickableViewAccessibility")
    fun setUp() {
        binding.categoryHopperFrame.isVisible = false
        binding.roundedCategoryHopper.downCategory.setOnClickListener {
            controller.jumpToNextCategory(true)
        }
        binding.roundedCategoryHopper.upCategory.setOnClickListener {
            controller.jumpToNextCategory(false)
        }
        binding.roundedCategoryHopper.downCategory.setOnLongClickListener {
            binding.libraryGridRecycler.recycler.scrollToPosition(controller.adapter.itemCount - 1)
            true
        }
        binding.roundedCategoryHopper.upCategory.setOnLongClickListener {
            binding.libraryGridRecycler.recycler.smoothScrollToTop()
            true
        }
        binding.roundedCategoryHopper.categoryButton.setOnClickListener {
            val items = controller.presenter.categories.map { category ->
                MaterialMenuSheet.MenuSheetItem(
                    category.order,
                    text = category.name +
                        if (controller.adapter.showNumber && controller.adapter.itemsPerCategory[category.id] != null) {
                            " (${controller.adapter.itemsPerCategory[category.id]})"
                        } else {
                            ""
                        },
                )
            }
            if (items.isEmpty()) return@setOnClickListener
            MaterialMenuSheet(
                controller.activity!!,
                items,
                it.context.getString(MR.strings.jump_to_category),
                controller.activeCategory,
                300.dpToPx,
            ) { _, item ->
                controller.scrollToHeader(item)
                true
            }.show()
        }
        controller.catGestureDetector = GestureDetector(binding.root.context, LibraryCategoryGestureDetector(controller))

        binding.roundedCategoryHopper.categoryButton.setOnLongClickListener {
            when (preferences.hopperLongPressAction().get()) {
                5 -> controller.openRandomManga(true)
                4 -> controller.openRandomManga(false)
                3 -> controller.showGroupOptions()
                2 -> controller.showDisplayOptions()
                1 -> if (controller.canCollapseOrExpandCategory() != null) controller.presenter.toggleAllCategoryVisibility()
                else -> if (!controller.isSubClass) {
                    controller.activityBinding?.searchToolbar?.menu?.performIdentifierAction(
                        R.id.action_search,
                        0,
                    )
                }
            }
            true
        }

        val gravityPref = if (!hasMoved) {
            Random.nextInt(0..2)
        } else {
            preferences.hopperGravity().get()
        }
        hide(preferences.hideHopper().get())
        binding.categoryHopperFrame.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            gravity = Gravity.TOP or when (gravityPref) {
                0 -> Gravity.LEFT
                2 -> Gravity.RIGHT
                else -> Gravity.CENTER
            }
        }
        gravity = gravityPref

        val gestureDetector = GestureDetector(binding.root.context, LibraryGestureDetector(controller))
        with(binding.roundedCategoryHopper) {
            listOf(categoryHopperLayout, upCategory, downCategory, categoryButton).forEach {
                it.setOnTouchListener { _, event ->
                    if (event?.action == MotionEvent.ACTION_DOWN) {
                        animatorSet?.end()
                    }
                    if (event?.action == MotionEvent.ACTION_UP) {
                        val result = gestureDetector.onTouchEvent(event)
                        if (!result) {
                            binding.categoryHopperFrame.animate().setDuration(150L).translationX(0f)
                                .start()
                        }
                        result
                    } else {
                        gestureDetector.onTouchEvent(event)
                    }
                }
            }
        }
    }

    fun updateY(windowInsets: WindowInsetsCompat? = null) {
        val view = controller.view ?: return
        val insets = windowInsets ?: view.rootWindowInsetsCompat
        val bottomNav = if (controller.isSubClass) null else controller.activityBinding?.bottomNav
        val listOfYs = mutableListOf(
            binding.filterBottomSheet.filterBottomSheet.y,
            bottomNav?.y ?: binding.filterBottomSheet.filterBottomSheet.y,
        )
        val insetBottom = insets?.getInsets(systemBars())?.bottom ?: 0
        if (!preferences.autohideHopper().get() || bottomNav == null) {
            listOfYs.add(view.height - (insetBottom).toFloat())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && insets?.isImeVisible() == true) {
            val insetKey = insets.getInsets(ime() or systemBars()).bottom
            listOfYs.add(view.height - (insetKey).toFloat())
        }
        binding.categoryHopperFrame.y = -binding.categoryHopperFrame.height +
            (listOfYs.minOrNull() ?: binding.filterBottomSheet.filterBottomSheet.y) +
            offset +
            binding.libraryGridRecycler.recycler.translationY
        if (view.height - insetBottom < binding.categoryHopperFrame.y) {
            binding.jumperCategoryText.translationY =
                -(binding.categoryHopperFrame.y - (view.height - insetBottom)) +
                binding.libraryGridRecycler.recycler.translationY
        } else {
            binding.jumperCategoryText.translationY = binding.libraryGridRecycler.recycler.translationY
        }
    }

    /** Puts it back to where it is before scrolling hides it. */
    fun reset() {
        animation?.cancel()
        offset = 0f
    }

    fun hide(hide: Boolean) {
        binding.categoryHopperFrame.isVisible = !controller.singleCategory && !hide
        binding.jumperCategoryText.isVisible = !hide
    }

    fun showSlideAnimation() {
        isAnimating = true
        val slide = 25f.dpToPx
        val animatorSet = AnimatorSet()
        this.animatorSet = animatorSet
        val animations = listOf(
            slideAnimation(0f, slide, 200),
            slideAnimation(slide, -slide),
            slideAnimation(-slide, slide),
            slideAnimation(slide, -slide),
            slideAnimation(-slide, 0f, 233),
        )
        animatorSet.playSequentially(animations)
        animatorSet.startDelay = 1250
        animatorSet.doOnEnd {
            binding.categoryHopperFrame.translationX = 0f
            isAnimating = false
            this.animatorSet = null
        }
        animatorSet.start()
    }

    private fun slideAnimation(from: Float, to: Float, duration: Long = 400): ObjectAnimator {
        return ObjectAnimator.ofFloat(binding.categoryHopperFrame, View.TRANSLATION_X, from, to)
            .setDuration(duration)
    }

    /** Shows which way the arrows go, and what the library's grouped by. */
    fun updateIcons() {
        val isSingleCategory = !controller.presenter.showAllCategories && !controller.presenter.forceShowAllCategories
        val context = binding.roundedCategoryHopper.root.context
        binding.roundedCategoryHopper.upCategory.setImageDrawable(
            context.contextCompatDrawable(
                if (isSingleCategory) {
                    R.drawable.ic_arrow_start_24dp
                } else {
                    R.drawable.ic_expand_less_24dp
                },
            ),
        )
        binding.roundedCategoryHopper.downCategory.setImageDrawable(
            context.contextCompatDrawable(
                if (isSingleCategory) {
                    R.drawable.ic_arrow_end_24dp
                } else {
                    R.drawable.ic_expand_more_24dp
                },
            ),
        )
        binding.roundedCategoryHopper.categoryButton.setImageDrawable(
            context.contextCompatDrawable(
                LibraryGroup.groupTypeDrawableRes(controller.presenter.groupType),
            ),
        )
    }
}
