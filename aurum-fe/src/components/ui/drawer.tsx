import { useLayoutEffect, useRef, useState } from "react";
import type { ComponentProps } from "react";
import { Drawer as DrawerPrimitive } from "vaul";
import { cn } from "@/lib/utils";

const SCROLL_LOCK_CLASS = "drawer-scroll-lock";

export function Drawer({
	open: openProp,
	defaultOpen,
	onOpenChange,
	...props
}: ComponentProps<typeof DrawerPrimitive.Root>) {
	const [uncontrolledOpen, setUncontrolledOpen] = useState(defaultOpen ?? false);
	const isControlled = openProp !== undefined;
	const isOpen = isControlled ? openProp : uncontrolledOpen;
	const savedScroll = useRef<{ x: number; y: number } | null>(null);

	const handleOpenChange = (next: boolean) => {
		if (!isControlled) setUncontrolledOpen(next);
		onOpenChange?.(next);
	};

	useLayoutEffect(() => {
		if (!isOpen) return;
		savedScroll.current = { x: window.scrollX, y: window.scrollY };
		const { body } = document;
		// Own the lock: vaul 1.1.2 skips its body offset when iOS runs standalone
		// and scrolls the page to the top, so the scrolled page appears to jump.
		body.style.top = `-${savedScroll.current.y}px`;
		body.classList.add(SCROLL_LOCK_CLASS);
		return () => {
			body.classList.remove(SCROLL_LOCK_CLASS);
			body.style.top = "";
			const saved = savedScroll.current;
			savedScroll.current = null;
			if (saved) window.scrollTo(saved.x, saved.y);
		};
	}, [isOpen]);

	return (
		<DrawerPrimitive.Root
			{...props}
			noBodyStyles
			// vaul 1.1.2 negates this name: false disables its iOS scrollTo(0, 0)
			// path so the lock above is the only one.
			disablePreventScroll={false}
			open={isOpen}
			defaultOpen={defaultOpen}
			onOpenChange={handleOpenChange}
		/>
	);
}

export const DrawerTrigger = DrawerPrimitive.Trigger;
export const DrawerClose = DrawerPrimitive.Close;
export const DrawerPortal = DrawerPrimitive.Portal;

export function DrawerOverlay({
	className,
	...props
}: ComponentProps<typeof DrawerPrimitive.Overlay>) {
	return (
		<DrawerPrimitive.Overlay
			className={cn("fixed inset-0 z-50 bg-black/50", className)}
			{...props}
		/>
	);
}

export function DrawerContent({
	className,
	children,
	...props
}: ComponentProps<typeof DrawerPrimitive.Content>) {
	return (
		<DrawerPortal>
			<DrawerOverlay />
			<DrawerPrimitive.Content
				className={cn(
					"bg-background fixed inset-x-0 bottom-0 z-50 mt-24 flex max-h-[85dvh] flex-col rounded-t-xl border-t",
					className
				)}
				{...props}
			>
				<div className="bg-muted mx-auto mt-4 h-1.5 w-[100px] shrink-0 rounded-full" />
				{children}
			</DrawerPrimitive.Content>
		</DrawerPortal>
	);
}

export function DrawerHeader({ className, ...props }: ComponentProps<"div">) {
	return (
		<div
			className={cn("flex flex-col gap-1.5 p-4", className)}
			{...props}
		/>
	);
}

export function DrawerFooter({ className, ...props }: ComponentProps<"div">) {
	return (
		<div
			className={cn("mt-auto flex flex-col gap-2 p-4", className)}
			{...props}
		/>
	);
}

export function DrawerTitle({ className, ...props }: ComponentProps<typeof DrawerPrimitive.Title>) {
	return (
		<DrawerPrimitive.Title
			className={cn("text-foreground text-lg font-semibold", className)}
			{...props}
		/>
	);
}

export function DrawerDescription({
	className,
	...props
}: ComponentProps<typeof DrawerPrimitive.Description>) {
	return (
		<DrawerPrimitive.Description
			className={cn("text-muted-foreground text-sm", className)}
			{...props}
		/>
	);
}
