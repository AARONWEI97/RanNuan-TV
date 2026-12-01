import { ArrowDownUp, ChevronDown, Layers3, RotateCcw, SlidersHorizontal } from 'lucide-react';
import './category-filters.css';

const sortOptions = [
  { value: 'default', label: '默认排序' },
  { value: 'name', label: '按名称排序' },
  { value: 'year', label: '按年份排序' },
  { value: 'source', label: '按来源排序' },
] as const;

export type SortKey = (typeof sortOptions)[number]['value'];

interface FilterOption {
  label: string;
  count?: number;
}

interface Props {
  categories?: FilterOption[];
  sources: FilterOption[];
  category: string | null;
  source: string | null;
  sort: SortKey;
  disabled: boolean;
  onCategoryChange: (value: string | null) => void;
  onSourceChange: (value: string | null) => void;
  onSortChange: (value: SortKey) => void;
  onReset: () => void;
}

export default function CategoryFilters({
  categories, sources, category, source, sort, disabled,
  onCategoryChange, onSourceChange, onSortChange, onReset,
}: Props) {
  const canReset = category !== null || source !== null || sort !== 'default';

  return (
    <div className="category-filters-shell">
      <section className="category-filters" aria-label="筛选与排序">
        {!!categories?.length && (
          <div className="category-filter-row category-filter-primary" role="group" aria-label="分类">
            <span className="category-filter-label" aria-hidden="true"><SlidersHorizontal size={15} />分类</span>
            <FilterOptions allLabel="全部" options={categories} selected={category} onChange={onCategoryChange} />
          </div>
        )}
        <div className="category-filter-row category-filter-secondary">
          <div className="category-filter-sources" role="group" aria-label="片源">
            <span className="category-filter-label" aria-hidden="true"><Layers3 size={15} />片源</span>
            <FilterOptions allLabel="全部片源" options={sources} selected={source} onChange={onSourceChange} disabled={disabled} />
          </div>
          <div className="category-filter-actions">
            {canReset && (
              <button type="button" className="category-filter-reset" onClick={onReset}>
                <RotateCcw size={14} aria-hidden="true" />重置
              </button>
            )}
            <label className="category-sort">
              <ArrowDownUp size={14} aria-hidden="true" />
              <select aria-label="排序" value={sort} disabled={disabled} onChange={event => {
                const option = sortOptions.find(({ value }) => value === event.target.value);
                if (option) onSortChange(option.value);
              }}>
                {sortOptions.map(({ value, label }) => <option key={value} value={value}>{label}</option>)}
              </select>
              <ChevronDown size={14} aria-hidden="true" />
            </label>
          </div>
        </div>
      </section>
    </div>
  );
}

function FilterOptions({ allLabel, options, selected, onChange, disabled }: {
  allLabel: string;
  options: FilterOption[];
  selected: string | null;
  onChange: (value: string | null) => void;
  disabled?: boolean;
}) {
  return (
    <div className="category-filter-options">
      <button type="button" aria-pressed={selected === null} disabled={disabled} onClick={() => onChange(null)}>
        {allLabel}
      </button>
      {options.map(({ label, count }) => (
        <button type="button" key={label} aria-pressed={selected === label} disabled={disabled} onClick={() => onChange(label)}>
          {label}
          {!!count && <span className="category-filter-count">{count.toLocaleString('zh-CN')}</span>}
        </button>
      ))}
    </div>
  );
}
