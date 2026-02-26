package com.aipdfreader.app;

import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class SelectPdfAdapter extends RecyclerView.Adapter<SelectPdfAdapter.SelectPdfViewHolder> {

    private final List<PdfFile> pdfFiles;
    private final List<PdfFile> selectedPdfs = new ArrayList<>();

    public SelectPdfAdapter(List<PdfFile> pdfFiles) {
        this.pdfFiles = pdfFiles;
    }

    @NonNull
    @Override
    public SelectPdfViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.list_item_select_pdf, parent, false);
        return new SelectPdfViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull SelectPdfViewHolder holder, int position) {
        PdfFile pdfFile = pdfFiles.get(position);
        holder.pdfName.setText(pdfFile.getName());
        holder.pdfSize.setText(Formatter.formatShortFileSize(holder.itemView.getContext(), pdfFile.getSize()));

        holder.checkBox.setOnCheckedChangeListener(null);
        holder.checkBox.setChecked(selectedPdfs.contains(pdfFile));

        holder.checkBox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                if (!selectedPdfs.contains(pdfFile)) {
                    selectedPdfs.add(pdfFile);
                }
            } else {
                selectedPdfs.remove(pdfFile);
            }
        });

        holder.itemView.setOnClickListener(v -> holder.checkBox.performClick());
    }

    @Override
    public int getItemCount() {
        return pdfFiles.size();
    }

    public List<PdfFile> getSelectedPdfs() {
        return selectedPdfs;
    }

    static class SelectPdfViewHolder extends RecyclerView.ViewHolder {
        TextView pdfName, pdfSize;
        CheckBox checkBox;

        public SelectPdfViewHolder(@NonNull View itemView) {
            super(itemView);
            pdfName = itemView.findViewById(R.id.pdfName);
            pdfSize = itemView.findViewById(R.id.pdfSize);
            checkBox = itemView.findViewById(R.id.pdfSelectCheckBox);
        }
    }
}
