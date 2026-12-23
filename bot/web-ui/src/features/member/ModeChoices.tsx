import { CheckCircle2 } from 'lucide-react';
import { OptionCard } from '../../shared/OptionCard';
import type { OptionItem } from '../../types';

/** The delivery-mode cards, used at opt-in and on the Delivery tab. */
export function ModeChoices({
  options,
  value,
  onChange,
}: {
  options: OptionItem[];
  value: string;
  onChange: (id: string) => void;
}) {
  return (
    <div className="grid-2">
      {options.map((opt) => (
        <OptionCard key={opt.id} selected={value === opt.id} onClick={() => onChange(opt.id)}>
          <div className="row-between">
            <strong>{opt.label}</strong>
            {value === opt.id && <CheckCircle2 size={16} color="#8ea1ff" />}
          </div>
          <p className="subtle" style={{ marginTop: 4 }}>
            {opt.description}
          </p>
        </OptionCard>
      ))}
    </div>
  );
}
