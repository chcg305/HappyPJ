package com.kookmin.happyproject.data;

public interface RepoCallback<T> {
    void onResult(T data);
    void onError(Exception e);
}
