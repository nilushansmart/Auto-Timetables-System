import { useEffect, useState } from 'react';
import { animate, useMotionValue, useReducedMotion } from 'motion/react';
import { MOTION_EASE } from '../../motion';

export const CountUpNumber = ({
  value = 0,
  decimals = 0,
  prefix = '',
  suffix = '',
  duration = 0.45,
}) => {
  const prefersReduced = useReducedMotion();
  const target = Number.isFinite(Number(value)) ? Number(value) : 0;
  const motionVal = useMotionValue(0);
  const [animatedValue, setAnimatedValue] = useState(0);

  useEffect(() => {
    if (prefersReduced) return undefined;
    const controls = animate(motionVal, target, {
      duration,
      ease: MOTION_EASE,
      onUpdate: (latest) => setAnimatedValue(latest),
    });
    return () => controls.stop();
  }, [motionVal, target, duration, prefersReduced]);

  const raw = prefersReduced ? target : animatedValue;
  const formatted = decimals > 0 ? raw.toFixed(decimals) : Math.round(raw).toLocaleString();

  return (
    <span className="tabular-nums">
      {prefix}
      {formatted}
      {suffix}
    </span>
  );
};

export default CountUpNumber;
