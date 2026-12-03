export const MOTION_DURATION = {
  instant: 0.15,
  fast: 0.2,
  normal: 0.28,
  page: 0.35,
};

export const MOTION_EASE = [0.22, 1, 0.36, 1];

export const pageVariants = {
  initial: { opacity: 0, y: 10 },
  animate: {
    opacity: 1,
    y: 0,
    transition: { duration: MOTION_DURATION.page, ease: MOTION_EASE },
  },
  exit: {
    opacity: 0,
    y: -8,
    transition: { duration: MOTION_DURATION.fast, ease: MOTION_EASE },
  },
};

export const stepSlideVariants = {
  enter: (direction = 1) => ({
    opacity: 0,
    x: direction >= 0 ? 28 : -28,
  }),
  center: {
    opacity: 1,
    x: 0,
    transition: { duration: MOTION_DURATION.normal, ease: MOTION_EASE },
  },
  exit: (direction = 1) => ({
    opacity: 0,
    x: direction >= 0 ? -24 : 24,
    transition: { duration: MOTION_DURATION.fast, ease: MOTION_EASE },
  }),
};

export const expandPanelVariants = {
  initial: { opacity: 0, y: -6, scaleY: 0.96 },
  animate: {
    opacity: 1,
    y: 0,
    scaleY: 1,
    transition: { duration: MOTION_DURATION.fast, ease: MOTION_EASE },
  },
  exit: {
    opacity: 0,
    y: -4,
    scaleY: 0.96,
    transition: { duration: MOTION_DURATION.instant, ease: MOTION_EASE },
  },
};

export const drawerSlideVariants = {
  initial: { opacity: 0, x: 40 },
  animate: {
    opacity: 1,
    x: 0,
    transition: { duration: MOTION_DURATION.normal, ease: MOTION_EASE },
  },
  exit: {
    opacity: 0,
    x: 40,
    transition: { duration: MOTION_DURATION.fast, ease: MOTION_EASE },
  },
};

export const cardStaggerVariants = {
  initial: {},
  animate: {
    transition: {
      staggerChildren: 0.04,
      delayChildren: 0.02,
    },
  },
};

export const cardItemVariants = {
  initial: { opacity: 0, y: 8 },
  animate: {
    opacity: 1,
    y: 0,
    transition: { duration: MOTION_DURATION.fast, ease: MOTION_EASE },
  },
};

export const interactiveCardMotion = {
  whileHover: { y: -2, scale: 1.005 },
  whileTap: { scale: 0.99 },
  transition: { duration: MOTION_DURATION.instant, ease: MOTION_EASE },
};
