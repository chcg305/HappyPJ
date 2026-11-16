package com.kookmin.happyproject.doc;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Slot;

import java.util.ArrayList;
import java.util.List;

/** S-12 칸 목록 — 하나만 고른다.  담당 : 이슬롬벡 */
class ShareSlotAdapter extends RecyclerView.Adapter<ShareSlotAdapter.Holder> {

    interface Rules {
        /** 이 칸을 고를 수 있나 — 남이 채운 칸은 팀장과 채운 사람만 덮어쓴다 (문서 탭 [바꾸기] 와 같은 규칙) */
        boolean canPick(Slot slot);
    }

    private final Rules rules;
    private final String unplacedLabel;
    private List<Slot> items = new ArrayList<>();
    private Slot recommended;
    private Slot picked;
    private Runnable onPickChanged = () -> { };

    ShareSlotAdapter(Rules rules, String unplacedLabel) {
        this.rules = rules;
        this.unplacedLabel = unplacedLabel;
    }

    /** recommended 가 있으면 목록 맨 위에 두고 미리 골라 둔다 (F-33) */
    void setItems(List<Slot> sortedSlots, Slot recommended) {
        this.recommended = recommended;
        items = new ArrayList<>();
        if (recommended != null) items.add(recommended);
        for (Slot s : sortedSlots) if (s != recommended) items.add(s);
        picked = recommended != null && rules.canPick(recommended) ? recommended : null;
        notifyDataSetChanged();
        onPickChanged.run();
    }

    void setOnPickChanged(Runnable r) { onPickChanged = r; }

    Slot picked() { return picked; }

    @NonNull @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_share_slot, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Slot s = items.get(position);
        boolean filled = SlotFillSheet.isFilled(s);
        boolean enabled = rules.canPick(s);

        String phase = s.phase == null || s.phase.isEmpty() ? unplacedLabel : s.phase;
        h.tvPhase.setText(phase);
        h.tvTitle.setText(s.title);
        // 추천 이유는 쓰지 않는다. 표시만 한다 (스펙 3.1)
        h.tvRecommend.setVisibility(s == recommended ? View.VISIBLE : View.GONE);
        // 이미 채운 칸은 넣으면 덮어쓴다는 것을 알 수 있게 태그를 단다
        h.tvFilled.setVisibility(filled ? View.VISIBLE : View.GONE);
        h.ivRadio.setImageResource(s == picked ? R.drawable.ic_radio_on : R.drawable.ic_radio_off);
        h.itemView.setSelected(s == picked);
        h.itemView.setEnabled(enabled);
        h.itemView.setAlpha(enabled ? 1f : 0.4f);
        h.itemView.setOnClickListener(enabled ? x -> {
            picked = s;
            notifyDataSetChanged();
            onPickChanged.run();
        } : null);
    }

    @Override public int getItemCount() { return items.size(); }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView ivRadio;
        final TextView tvPhase, tvTitle, tvRecommend, tvFilled;

        Holder(View v) {
            super(v);
            ivRadio = v.findViewById(R.id.ivShareRadio);
            tvPhase = v.findViewById(R.id.tvSharePhase);
            tvTitle = v.findViewById(R.id.tvShareTitle);
            tvRecommend = v.findViewById(R.id.tvShareRecommend);
            tvFilled = v.findViewById(R.id.tvShareFilled);
        }
    }
}
