package com.example.novelapp;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;

public class BookPagerAdapter extends FragmentStateAdapter {

    private final Fragment introFragment;
    private final BookReaderFragment readerFragment;

    public BookPagerAdapter(@NonNull AppCompatActivity fa, Fragment intro, BookReaderFragment reader) {
        super(fa);
        this.introFragment = intro;
        this.readerFragment = reader;
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
        return position == 0 ? introFragment : readerFragment;
    }

    @Override
    public int getItemCount() { return 2; }

    public BookReaderFragment getReaderFragment() { return readerFragment; }
}
