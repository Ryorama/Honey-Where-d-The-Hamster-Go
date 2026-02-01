package com.ryorama.wthg.utils;

public interface IHamsterAccessor {
    boolean hasEatenNuke();
    void setHasEatenNuke(boolean value);
    int getNukeTimer();
    void setNukeTimer(int ticks);
}
