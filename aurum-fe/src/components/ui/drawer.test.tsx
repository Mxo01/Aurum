import { fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { Drawer, DrawerClose, DrawerContent, DrawerTitle, DrawerTrigger } from "./drawer";

const SCROLL_LOCK_CLASS = "drawer-scroll-lock";
const SAVED_SCROLL_X = 12;
const SAVED_SCROLL_Y = 480;
const NEGATED_SCROLL_TOP = `-${SAVED_SCROLL_Y}px`;
const EMPTY_TOP = "";
const TRIGGER_LABEL = "Open sheet";
const CLOSE_LABEL = "Close sheet";
const TITLE_TEXT = "Sheet title";

function stubScrollPosition(x = SAVED_SCROLL_X, y = SAVED_SCROLL_Y) {
	vi.spyOn(window, "scrollX", "get").mockReturnValue(x);
	vi.spyOn(window, "scrollY", "get").mockReturnValue(y);
	const scrollTo = vi.spyOn(window, "scrollTo").mockImplementation(() => undefined);
	return scrollTo;
}

describe("Drawer", () => {
	beforeEach(() => {
		document.body.className = "";
		document.body.style.top = "";
	});

	afterEach(() => {
		vi.restoreAllMocks();
	});

	it("should lock the body at the scroll position and restore it when a controlled drawer closes", () => {
		// GIVEN
		const testSubject = Drawer;
		const Subject = testSubject;
		const scrollTo = stubScrollPosition();
		const onOpenChange = vi.fn();
		const { rerender } = render(
			<Subject
				open
				onOpenChange={onOpenChange}
			>
				<DrawerContent>
					<DrawerTitle>{TITLE_TEXT}</DrawerTitle>
				</DrawerContent>
			</Subject>
		);

		// WHEN
		expect(document.body).toHaveClass(SCROLL_LOCK_CLASS);
		expect(document.body.style.top).toBe(NEGATED_SCROLL_TOP);
		rerender(
			<Subject
				open={false}
				onOpenChange={onOpenChange}
			>
				<DrawerContent>
					<DrawerTitle>{TITLE_TEXT}</DrawerTitle>
				</DrawerContent>
			</Subject>
		);

		// THEN
		expect(document.body).not.toHaveClass(SCROLL_LOCK_CLASS);
		expect(document.body.style.top).toBe(EMPTY_TOP);
		expect(scrollTo).toHaveBeenCalledWith(SAVED_SCROLL_X, SAVED_SCROLL_Y);
	});

	it("should lock the body when opened uncontrolled by default and restore it on unmount", () => {
		// GIVEN
		const testSubject = Drawer;
		const Subject = testSubject;
		const scrollTo = stubScrollPosition();
		const onOpenChange = vi.fn();
		const { unmount } = render(
			<Subject
				defaultOpen
				onOpenChange={onOpenChange}
			>
				<DrawerContent>
					<DrawerTitle>{TITLE_TEXT}</DrawerTitle>
				</DrawerContent>
			</Subject>
		);
		expect(document.body).toHaveClass(SCROLL_LOCK_CLASS);
		expect(document.body.style.top).toBe(NEGATED_SCROLL_TOP);

		// WHEN
		unmount();

		// THEN
		expect(document.body).not.toHaveClass(SCROLL_LOCK_CLASS);
		expect(document.body.style.top).toBe(EMPTY_TOP);
		expect(scrollTo).toHaveBeenCalledWith(SAVED_SCROLL_X, SAVED_SCROLL_Y);
		expect(onOpenChange).not.toHaveBeenCalled();
	});

	it("should open and close an uncontrolled drawer through its trigger and report the change", () => {
		// GIVEN
		const testSubject = Drawer;
		const Subject = testSubject;
		stubScrollPosition();
		const onOpenChange = vi.fn();
		render(
			<Subject onOpenChange={onOpenChange}>
				<DrawerTrigger>{TRIGGER_LABEL}</DrawerTrigger>
				<DrawerContent>
					<DrawerTitle>{TITLE_TEXT}</DrawerTitle>
					<DrawerClose>{CLOSE_LABEL}</DrawerClose>
				</DrawerContent>
			</Subject>
		);
		expect(document.body).not.toHaveClass(SCROLL_LOCK_CLASS);

		// WHEN
		fireEvent.click(screen.getByRole("button", { name: TRIGGER_LABEL }));

		// THEN
		expect(screen.getByRole("dialog")).toBeInTheDocument();
		expect(document.body).toHaveClass(SCROLL_LOCK_CLASS);
		expect(document.body.style.top).toBe(NEGATED_SCROLL_TOP);
		expect(onOpenChange).toHaveBeenLastCalledWith(true);

		// WHEN
		fireEvent.click(screen.getByRole("button", { name: CLOSE_LABEL }));

		// THEN
		expect(onOpenChange).toHaveBeenLastCalledWith(false);
		expect(document.body).not.toHaveClass(SCROLL_LOCK_CLASS);
		expect(document.body.style.top).toBe(EMPTY_TOP);
	});

	it("should report open changes without releasing a controlled drawer", () => {
		// GIVEN
		const testSubject = Drawer;
		const Subject = testSubject;
		stubScrollPosition();
		const onOpenChange = vi.fn();
		render(
			<Subject
				open
				onOpenChange={onOpenChange}
			>
				<DrawerContent>
					<DrawerTitle>{TITLE_TEXT}</DrawerTitle>
					<DrawerClose>{CLOSE_LABEL}</DrawerClose>
				</DrawerContent>
			</Subject>
		);

		// WHEN
		fireEvent.click(screen.getByRole("button", { name: CLOSE_LABEL }));

		// THEN
		expect(onOpenChange).toHaveBeenCalledWith(false);
		expect(document.body).toHaveClass(SCROLL_LOCK_CLASS);
		expect(document.body.style.top).toBe(NEGATED_SCROLL_TOP);
	});
});
