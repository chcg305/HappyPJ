package com.kookmin.happyproject.doc;

import android.content.Context;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Slot;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 제출판 격자 (S-11). 한 줄에 칸 셋, 라벨 · 안내 · 새 단계 버튼은 한 줄 전체 (F-07).
 * 담당 : 이슬롬벡
 * 빈 단계는 접힌 한 줄(FOLDED)로 그린다 (F-12 · F-13). 무엇을 접을지는 DocFragment 가 정한다.
 * 칸을 길게 누르면 화면(DocFragment)에 알리기만 한다. 손을 떼면 폴더 고르기, 움직이면 끌기로 가르는 일은 SlotDragHelper 가 한다 (F-10 · F-11)
 */
public class SlotBoardAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onSlot(Slot slot);          // 짧게 누름 — 칸 채우기 (F-15 · F-20)
        void onSlotLong(Slot slot, View cell);   // 칸 길게 누름 — 폴더 고르기 또는 끌기. cell 은 끌 때 따라다닐 그림
        void onNewPhase();               // 맨 아래 새 단계 버튼 (F-23)
        void onTogglePhase(String phase); // 접힌 줄 · 펴 둔 단계 라벨을 누름 (F-13)
        void onFolderMenu(View anchor, String phase);
        void onAddFile(String phase);     // 폴더 맨 끝 "+ 파일 링크" 칸 — 드롭박스 링크 넣기 (v1.6)
    }

    static final int LABEL = 0, SLOT = 1, NEW_PHASE = 2, FOLDED = 3, ADD_FILE = 4, FOLDER = 5;

    /** 격자 한 항목. LABEL · FOLDED 는 text(와 phase), SLOT 은 slot 만 쓴다 */
    public static class Item {
        final int type; final String text; final Slot slot;
        final String phase;   // 안내 줄과 새 폴더 버튼에는 옮겨 넣을 폴더가 없다.
        Item(int type, String text, Slot slot, String phase) {
            this.type = type; this.text = text; this.slot = slot; this.phase = phase;
        }
        static Item label(String t) { return new Item(LABEL, t, null, null); }
        static Item folder(String phase) { return new Item(FOLDER, phase, null, phase); }
        static Item toggleLabel(String t, String phase) { return new Item(FOLDED, t, null, phase); }
        static Item folded(String t, String phase) { return new Item(FOLDED, t, null, phase); }
        static Item slot(Slot s) { return new Item(SLOT, null, s, null); }
        static Item addFile(String phase) { return new Item(ADD_FILE, null, null, phase); }
        static Item newPhase(String t) { return new Item(NEW_PHASE, t, null, null); }
    }

    private final List<Item> items = new ArrayList<>();
    private final Listener listener;
    private Map<String, Task> tasks;
    private Map<String, Member> members;
    // 끄는 중인 칸. 끄는 동안 목록을 다시 그려도 원래 자리가 흐리게 남게 한다
    private String draggingSlotId;

    public SlotBoardAdapter(Listener listener) { this.listener = listener; }

    // 폴더 이름 수정 · 삭제는 저장소가 팀장만 받는다(계약 deletePhase · renamePhase). 팀원에게는 ⋮ 를 그리지 않는다
    private boolean folderMenu;
    void setFolderMenu(boolean show) { folderMenu = show; }

    public void setItems(List<Item> list, Map<String, Task> tasks, Map<String, Member> members) {
        items.clear();
        items.addAll(list);
        this.tasks = tasks;
        this.members = members;
        notifyDataSetChanged();
    }

    void setDraggingSlotId(String slotId) { draggingSlotId = slotId; }

    /** 끌기가 끝났다. 흐리게 둔 칸이 화면 밖 캐시에 있어도 다시 묶이도록 그 항목을 바뀐 것으로 알린다 */
    void clearDragging() {
        String id = draggingSlotId;
        draggingSlotId = null;
        if (id == null) return;
        for (int i = 0; i < items.size(); i++) {
            Slot s = items.get(i).slot;
            if (s != null && id.equals(s.slotId)) notifyItemChanged(i);
        }
    }

    /**
     * 그 자리에 칸을 놓으면 들어갈 폴더. 놓을 수 없는 자리(미배치 줄 · 안내 · 새 폴더 버튼)는 null (F-11).
     */
    String dropPhaseAt(int position) {
        if (position < 0 || position >= items.size()) return null;
        Item it = items.get(position);
        if (it.type == SLOT) return it.slot.phase == null || it.slot.phase.isEmpty() ? null : it.slot.phase;
        return it.phase;
    }

    /** 라벨 · 버튼은 한 줄 전체(3), 칸은 1 */
    public GridLayoutManager.SpanSizeLookup spanLookup() {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) {
                int t = items.get(position).type;
                return t == SLOT || t == ADD_FILE ? 1 : 3;
            }
        };
    }

    @Override public int getItemViewType(int position) { return items.get(position).type; }
    @Override public int getItemCount() { return items.size(); }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (viewType == SLOT || viewType == ADD_FILE) return new SlotHolder(inf.inflate(R.layout.item_doc_slot, parent, false));
        // 접힌 줄은 카드 모양이라 레이아웃이 따로다. 글자 칸 id 는 같아서 LabelHolder 를 같이 쓴다
        if (viewType == FOLDED || viewType == FOLDER) {
            return new LabelHolder(inf.inflate(R.layout.item_doc_folded, parent, false));
        }
        return new LabelHolder(inf.inflate(R.layout.item_doc_label, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Item it = items.get(position);
        if (holder instanceof LabelHolder) {
            LabelHolder label = (LabelHolder) holder;
            TextView tv = label.tv;
            tv.setText(it.text);
            if (label.menu != null) {
                tv.setOnClickListener(it.type == FOLDED ? v -> listener.onTogglePhase(it.phase) : null);
                label.menu.setContentDescription(tv.getContext().getString(R.string.doc_folder_menu, it.phase));
                label.menu.setVisibility(folderMenu ? View.VISIBLE : View.GONE);
                label.menu.setOnClickListener(folderMenu ? v -> listener.onFolderMenu(v, it.phase) : null);
                return;
            }
            boolean button = it.type == NEW_PHASE;
            tv.setBackgroundResource(button ? R.drawable.bg_dashed : 0);
            if (button) {
                tv.setTextAppearance(R.style.Text_Section);
                tv.setTextColor(ContextCompat.getColor(tv.getContext(), R.color.primary));
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(0, 0, 0, 0);
                tv.setMinHeight(tv.getResources().getDimensionPixelSize(R.dimen.button_height));
                tv.setContentDescription(tv.getContext().getString(R.string.doc_new_phase_title));
                tv.setOnClickListener(v -> listener.onNewPhase());
            }
            else {
                tv.setTextColor(ContextCompat.getColor(tv.getContext(), R.color.sub));
                tv.setOnClickListener(null);
                tv.setClickable(false);
            }
            return;
        }
        if (it.type == ADD_FILE) { bindAddFile((SlotHolder) holder, it.phase); return; }
        bindSlot((SlotHolder) holder, it.slot);
    }

    /** 폴더 맨 끝의 "+ 파일 링크" 칸. 칸과 같은 모양을 쓰되 사람 · 날짜는 숨긴다 (v1.6) */
    private void bindAddFile(SlotHolder h, String phase) {
        Context c = h.itemView.getContext();
        h.root.setBackgroundResource(R.drawable.bg_dashed);
        styleTop(h.tvTop, c.getString(R.string.doc_plus), 0, R.color.primary);
        h.tvCheck.setVisibility(View.GONE);
        h.tvTitle.setText(R.string.doc_add_file_tile);
        h.tvAvatar.setVisibility(View.GONE);
        h.tvBottom.setText("");
        h.root.setOnClickListener(v -> listener.onAddFile(phase));
        h.root.setOnLongClickListener(null);
        h.root.setLongClickable(false);
        resetDragLook(h, null);
    }

    private void bindSlot(SlotHolder h, Slot s) {
        Context c = h.itemView.getContext();
        boolean filled = s.linkUrl != null && !s.linkUrl.isEmpty();
        boolean unplaced = s.phase == null || s.phase.isEmpty();

        h.tvTitle.setText(s.title);
        h.tvCheck.setVisibility(filled ? View.VISIBLE : View.GONE);
        // F-04 · F-05: 빈 칸은 회색 점선 + "+", 채운 칸은 흰 카드 + 태그 + 체크, 미배치는 primary 점선 + NEW
        if (filled) {
            h.root.setBackgroundResource(R.drawable.bg_card);
            styleTop(h.tvTop, c.getString(R.string.doc_filled_badge), R.drawable.bg_tag_primary, R.color.primary);
        } else if (unplaced) {
            h.root.setBackgroundResource(R.drawable.bg_dashed);
            styleTop(h.tvTop, c.getString(R.string.doc_new_badge), R.drawable.bg_tag_primary, R.color.primary);
        } else {
            h.root.setBackgroundResource(R.drawable.bg_dashed_muted);
            styleTop(h.tvTop, c.getString(R.string.doc_plus), 0, R.color.muted);
        }

        // F-06: 채웠으면 채운 사람 + 채운 날, 비었으면 업무 담당 + D-day (F-27)
        Task task = s.taskId == null ? null : tasks.get(s.taskId);
        String personUid = filled ? s.assigneeUid : (task == null ? "" : task.assigneeUid);
        Member m = personUid == null ? null : members.get(personUid);
        if (m != null) {
            h.tvAvatar.setVisibility(View.VISIBLE);
            Ui.bindAvatar(h.tvAvatar, m);   // 팀장이면 👑 (v1.5)
        } else {
            h.tvAvatar.setVisibility(View.GONE);
        }
        h.tvBottom.setTextColor(ContextCompat.getColor(c, R.color.sub));
        if (filled) {
            h.tvBottom.setText(s.filledAt == null ? ""
                    : DateFormat.format(c.getString(R.string.doc_filled_date), s.filledAt.toDate()));
        } else if (task != null && task.dueDate != null) {
            long d = Ui.daysUntil(task.dueDate.toDate());
            if (d > 0) h.tvBottom.setText(c.getString(R.string.doc_dday_format, d));
            else if (d == 0) h.tvBottom.setText(R.string.doc_dday_today);
            else {
                h.tvBottom.setText(c.getString(R.string.doc_dday_over, -d));
                h.tvBottom.setTextColor(ContextCompat.getColor(c, R.color.late));
            }
        } else {
            h.tvBottom.setText("");
        }

        h.root.setOnClickListener(v -> listener.onSlot(s));
        // 단계를 폴더처럼 쓰려고 이미 놓인 칸 · 채운 칸도 옮길 수 있게 했다 (Q-13 · F-14 를 바꾸는 제안, PR 참고)
        h.root.setOnLongClickListener(v -> { listener.onSlotLong(s, h.itemView); return true; });
        resetDragLook(h, s);
    }

    /** 재사용되는 뷰에 끌기 때 바꾼 흐림 · 크기가 남지 않게 한다. 끄는 중인 칸만 흐리게 둔다 */
    private void resetDragLook(SlotHolder h, Slot s) {
        boolean dragging = s != null && s.slotId != null && s.slotId.equals(draggingSlotId);
        h.itemView.setAlpha(dragging ? SlotDragHelper.DRAG_ALPHA : 1f);
        h.itemView.setScaleX(1f);
        h.itemView.setScaleY(1f);
    }

    private static void styleTop(TextView tv, String text, int bgRes, int colorRes) {
        tv.setText(text);
        tv.setBackgroundResource(bgRes);
        tv.setTextColor(ContextCompat.getColor(tv.getContext(), colorRes));
        int pad = bgRes == 0 ? 0 : Ui.dp(tv.getContext(), 6);
        tv.setPadding(pad, 0, pad, 0);
        // 태그는 글자 너비만큼만 칠한다
        ViewGroup.LayoutParams lp = tv.getLayoutParams();
        if (lp instanceof android.widget.LinearLayout.LayoutParams) {
            android.widget.LinearLayout.LayoutParams ll = (android.widget.LinearLayout.LayoutParams) lp;
            ll.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            ll.weight = 0;
            tv.setLayoutParams(ll);
        }
    }

    static class LabelHolder extends RecyclerView.ViewHolder {
        final TextView tv;
        final View menu;
        LabelHolder(View v) {
            super(v);
            tv = v.findViewById(R.id.tvLabel);
            menu = v.findViewById(R.id.btnFolderMenu);
        }
    }

    static class SlotHolder extends RecyclerView.ViewHolder {
        final View root;
        final TextView tvTop, tvCheck, tvTitle, tvAvatar, tvBottom;
        SlotHolder(View v) {
            super(v);
            root = v.findViewById(R.id.llSlot);
            tvTop = v.findViewById(R.id.tvTop);
            tvCheck = v.findViewById(R.id.tvCheck);
            tvTitle = v.findViewById(R.id.tvSlotTitle);
            tvAvatar = v.findViewById(R.id.tvAvatar);
            tvBottom = v.findViewById(R.id.tvBottom);
        }
    }
}
