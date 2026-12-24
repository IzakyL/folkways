package io.github.izakyl.folkways.core.elementa.gui.ui.layout;

import dev.vfyjxf.taffy.geometry.FloatSize;
import dev.vfyjxf.taffy.geometry.TaffySize;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.AvailableSpace;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import dev.vfyjxf.taffy.style.LengthPercentage;
import dev.vfyjxf.taffy.style.LengthPercentageAuto;
import dev.vfyjxf.taffy.style.TaffyDimension;
import dev.vfyjxf.taffy.style.TaffyPosition;
import dev.vfyjxf.taffy.style.TaffyStyle;
import dev.vfyjxf.taffy.tree.NodeId;
import dev.vfyjxf.taffy.tree.TaffyTree;
import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import io.github.izakyl.folkways.core.elementa.gui.ui.style.Stylesheet;
import java.util.ArrayList;
import java.util.List;

/** The desk describes its boxes in Taffy units. Elementa receives the resulting pixel bounds. */
public final class Layout {
    private final TaffyStyle box = new TaffyStyle();
    private float paddingLeft;
    private float paddingRight;
    private float paddingTop;
    private float paddingBottom;

    public Layout() {
        box.flexDirection = FlexDirection.COLUMN;
    }

    public static void arrange(UIElement root, float width, float height) {
        TaffyTree tree = new TaffyTree();
        Branch branch = build(root, tree, List.of());
        tree.computeLayout(branch.id(), new TaffySize<>(AvailableSpace.definite(width), AvailableSpace.definite(height)));
        branch.place(tree, 0, 0);
    }

    private static Branch build(UIElement element, TaffyTree tree, List<Stylesheet> inherited) {
        var sheets = element.getStyle().resolve(inherited);
        Layout layout = element.getLayout();
        TaffyStyle style = layout.box.copy();
        element.getStyle().applyDefaults(style);
        // Desk windows are absolutely positioned and cannot contribute to their parent's measured size.
        if (element.getParent() == null) {
            if (style.size.width.isAuto()) {
                style.size.width = TaffyDimension.percent(1f);
            }
            if (style.size.height.isAuto()) {
                style.size.height = TaffyDimension.percent(1f);
            }
        }
        List<Branch> children = new ArrayList<>();
        for (UIElement child : element.getChildren()) {
            if (child.isDisplay()) {
                children.add(build(child, tree, sheets));
            }
        }
        NodeId id = children.isEmpty()
            ? tree.newLeafWithMeasure(style, (known, available) -> {
                float width = known.width;
                if (Float.isNaN(width)) {
                    float natural = element.intrinsicWidth();
                    width = Math.min(natural, available.width.unwrapOr(natural));
                }
                float height = Float.isNaN(known.height) ? element.intrinsicHeight(width) : known.height;
                return new FloatSize(width, height);
            })
            : tree.newWithChildren(style, children.stream().map(Branch::id).toList());
        return new Branch(element, id, children);
    }

    // A resize listener may add or remove controls. Place exactly the nodes measured in this pass.
    private record Branch(UIElement element, NodeId id, List<Branch> children) {
        void place(TaffyTree tree, float left, float top) {
            var bounds = tree.getLayout(id);
            float x = left + bounds.location().x;
            float y = top + bounds.location().y;
            Layout layout = element.getLayout();
            layout.paddingLeft = bounds.padding().left;
            layout.paddingRight = bounds.padding().right;
            layout.paddingTop = bounds.padding().top;
            layout.paddingBottom = bounds.padding().bottom;
            element.setBounds(x, y, bounds.size().width, bounds.size().height);
            for (Branch child : children) {
                child.place(tree, x - element.scrollX(), y - element.scrollY());
            }
        }
    }

    public Layout width(float value) {
        box.size.width = TaffyDimension.length(value);
        return this;
    }

    public Layout widthPercent(float value) {
        box.size.width = TaffyDimension.percent(value / 100f);
        return this;
    }

    public Layout widthAuto() {
        box.size.width = TaffyDimension.AUTO;
        return this;
    }

    public Layout minWidth(float value) {
        box.minSize.width = TaffyDimension.length(value);
        return this;
    }

    public Layout maxWidth(float value) {
        box.maxSize.width = TaffyDimension.length(value);
        return this;
    }

    public Layout maxWidthPercent(float value) {
        box.maxSize.width = TaffyDimension.percent(value / 100f);
        return this;
    }

    public Layout height(float value) {
        box.size.height = TaffyDimension.length(value);
        return this;
    }

    public Layout heightPercent(float value) {
        box.size.height = TaffyDimension.percent(value / 100f);
        return this;
    }

    public Layout heightAuto() {
        box.size.height = TaffyDimension.AUTO;
        return this;
    }

    public Layout minHeight(float value) {
        box.minSize.height = TaffyDimension.length(value);
        return this;
    }

    public Layout maxHeight(float value) {
        box.maxSize.height = TaffyDimension.length(value);
        return this;
    }

    public Layout flexDirection(FlexDirection value) {
        box.flexDirection = value;
        return this;
    }

    public Layout alignItems(AlignItems value) {
        box.alignItems = value;
        return this;
    }

    public Layout alignSelf(AlignItems value) {
        box.alignSelf = value;
        return this;
    }

    public Layout justifyContent(AlignContent value) {
        box.justifyContent = value;
        return this;
    }

    public Layout flexWrap(FlexWrap value) {
        box.flexWrap = value;
        return this;
    }

    public Layout positionType(TaffyPosition value) {
        box.position = value;
        return this;
    }

    public Layout flexGrow(float value) {
        box.flexGrow = value;
        return this;
    }

    public Layout flexShrink(float value) {
        box.flexShrink = value;
        return this;
    }

    public Layout gapAll(float value) {
        box.gap.width = box.gap.height = LengthPercentage.length(value);
        return this;
    }

    public float paddingLeft() {
        return paddingLeft;
    }

    public Layout paddingLeft(float value) {
        box.padding.left = LengthPercentage.length(value);
        return this;
    }

    public float paddingRight() {
        return paddingRight;
    }

    public Layout paddingRight(float value) {
        box.padding.right = LengthPercentage.length(value);
        return this;
    }

    public float paddingTop() {
        return paddingTop;
    }

    public Layout paddingTop(float value) {
        box.padding.top = LengthPercentage.length(value);
        return this;
    }

    public float paddingBottom() {
        return paddingBottom;
    }

    public Layout paddingBottom(float value) {
        box.padding.bottom = LengthPercentage.length(value);
        return this;
    }

    public Layout paddingHorizontal(float value) {
        return paddingLeft(value).paddingRight(value);
    }

    public Layout paddingVertical(float value) {
        return paddingTop(value).paddingBottom(value);
    }

    public Layout paddingAll(float value) {
        return paddingHorizontal(value).paddingVertical(value);
    }

    public Layout marginLeft(float value) {
        box.margin.left = LengthPercentageAuto.length(value);
        return this;
    }

    public Layout marginRight(float value) {
        box.margin.right = LengthPercentageAuto.length(value);
        return this;
    }

    public Layout marginTop(float value) {
        box.margin.top = LengthPercentageAuto.length(value);
        return this;
    }

    public Layout marginBottom(float value) {
        box.margin.bottom = LengthPercentageAuto.length(value);
        return this;
    }

    public Layout marginHorizontal(float value) {
        return marginLeft(value).marginRight(value);
    }

    public Layout marginVertical(float value) {
        return marginTop(value).marginBottom(value);
    }

    public Layout marginAll(float value) {
        return marginHorizontal(value).marginVertical(value);
    }

    public Layout left(float value) {
        box.inset.left = LengthPercentageAuto.length(value);
        return this;
    }

    public Layout leftPercent(float value) {
        box.inset.left = LengthPercentageAuto.percent(value / 100f);
        return this;
    }

    public Layout right(float value) {
        box.inset.right = LengthPercentageAuto.length(value);
        return this;
    }

    public Layout top(float value) {
        box.inset.top = LengthPercentageAuto.length(value);
        return this;
    }

    public Layout bottom(float value) {
        box.inset.bottom = LengthPercentageAuto.length(value);
        return this;
    }
}
